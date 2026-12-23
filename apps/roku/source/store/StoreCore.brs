' ANALO Roku store: core, budget guard and factory (stream S3). See apps/roku/README.md "Storage" for the layout.
'
' Registry layout (every section name starts with "a_"):
'   a_m          meta: v (schema version), pl (profile list)
'   a_p_<id>     per profile: pa (allowed ids), pd (denied ids), fv (favorites), mp (media preferences)
'   a_g_<id>     per profile progress: one key per content item
'   a_s          IPTV source settings. SENSITIVE: never synced, never logged.
'
' Every store method returns a result AA {ok as Boolean, reason as String}; reads return the value directly.
' Reasons: "readOnly" (newer schema), "budget", "write", "flush", "invalid", "limit", "notFound".

function AnaloStore_defaultConfig() as Object
    return {
        budgetBytes: 24576,            ' estimated, uncompressed; the platform limit is 32 KB compressed
        warnPercent: 80,
        maxProfiles: 8,
        maxFavorites: 500,
        maxProgressPerProfile: 100,
        entryOverhead: 4,              ' estimated per key/value pair
        sectionOverhead: 4             ' estimated per section, on top of its name
    }
end function

function AnaloStore_schemaVersion() as Integer
    return 1
end function

function AnaloStore_metaSection() as String
    return "a_m"
end function

function AnaloStore_sourceSection() as String
    return "a_s"
end function

function AnaloStore_profileSection(profileId as String) as String
    return "a_p_" + profileId
end function

function AnaloStore_progressSection(profileId as String) as String
    return "a_g_" + profileId
end function

' Sections that hold secrets. Sync code must never read them.
function AnaloStore_isSensitiveSection(name as String) as Boolean
    return name = AnaloStore_sourceSection()
end function

function AnaloStore_ok() as Object
    return { ok: true, reason: "" }
end function

function AnaloStore_fail(reason as String) as Object
    return { ok: false, reason: reason }
end function

' Opens the store over an adapter (see RegistryAdapter.brs). config may be invalid or partial.
function AnaloStore_open(adapter as Object, config = invalid as Dynamic) as Object
    cfg = AnaloStore_defaultConfig()
    if config <> invalid
        for each k in config
            cfg[k] = config[k]
        end for
    end if
    ctx = { adapter: adapter, cfg: cfg, used: 0, readOnly: false }

    version = adapter.read(AnaloStore_metaSection(), "v")
    if version <> invalid
        n = AnaloStore_parseNum(version)
        if n = invalid
            ctx.readOnly = true
        else if n > AnaloStore_schemaVersion()
            ctx.readOnly = true
        end if
    end if
    AnaloStore_recount(ctx)
    if version = invalid and not ctx.readOnly
        ' Not committed until the first logical write flushes; harmless if it is lost.
        AnaloStore_set(ctx, AnaloStore_metaSection(), "v", AnaloStore_schemaVersion().ToStr())
    end if

    store = { ctx: ctx }
    store.profiles = { ctx: ctx, list: AnaloStore_profilesList, get: AnaloStore_profilesGet, save: AnaloStore_profilesSave, remove: AnaloStore_profilesRemove }
    store.policy = { ctx: ctx, get: AnaloStore_policyGet, set: AnaloStore_policySet }
    store.favorites = { ctx: ctx, get: AnaloStore_favoritesGet, set: AnaloStore_favoritesSet, toggle: AnaloStore_favoritesToggle }
    store.media = { ctx: ctx, get: AnaloStore_mediaGet, set: AnaloStore_mediaSet }
    store.source = { ctx: ctx, get: AnaloStore_sourceGet, set: AnaloStore_sourceSet, clear: AnaloStore_sourceClear, describe: AnaloStore_sourceDescribe }
    store.progress = { ctx: ctx, get: AnaloStore_progressGet, list: AnaloStore_progressList, put: AnaloStore_progressPut, remove: AnaloStore_progressRemove, count: AnaloStore_progressCount }
    store.budget = { ctx: ctx, usage: AnaloStore_budgetUsage, recount: AnaloStore_budgetRecount }
    store.isReadOnly = function() as Boolean
        return m.ctx.readOnly
    end function
    return store
end function

' ---- size estimation -------------------------------------------------------------------------------------

function AnaloStore_entryCost(ctx as Object, key as String, value as String) as Integer
    return AnaloStore_byteLength(key) + AnaloStore_byteLength(value) + ctx.cfg.entryOverhead
end function

function AnaloStore_sectionCost(ctx as Object, name as String) as Integer
    return AnaloStore_byteLength(name) + ctx.cfg.sectionOverhead
end function

function AnaloStore_isOurs(name as String) as Boolean
    return Left(name, 2) = "a_"
end function

' Recomputes the estimate from what is actually stored (includes orphaned sections, so leaks are visible).
sub AnaloStore_recount(ctx as Object)
    total = 0
    adapter = ctx.adapter
    for each name in adapter.sections()
        if AnaloStore_isOurs(name)
            keys = adapter.keys(name)
            if keys.Count() > 0
                total = total + AnaloStore_sectionCost(ctx, name)
                for each key in keys
                    value = adapter.read(name, key)
                    if value = invalid then value = ""
                    total = total + AnaloStore_entryCost(ctx, key, value)
                end for
            end if
        end if
    end for
    ctx.used = total
end sub

' ---- guarded primitives ----------------------------------------------------------------------------------

' Estimated growth in bytes if (section,key) became value. Negative when it shrinks.
function AnaloStore_delta(ctx as Object, section as String, key as String, value as String) as Integer
    old = ctx.adapter.read(section, key)
    if old <> invalid then return AnaloStore_entryCost(ctx, key, value) - AnaloStore_entryCost(ctx, key, old)
    d = AnaloStore_entryCost(ctx, key, value)
    if ctx.adapter.keys(section).Count() = 0 then d = d + AnaloStore_sectionCost(ctx, section)
    return d
end function

' Writes unless that would exceed the budget. Never flushes; callers commit once per logical write.
function AnaloStore_set(ctx as Object, section as String, key as String, value as String) as Object
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    d = AnaloStore_delta(ctx, section, key, value)
    if d > 0 and ctx.used + d > ctx.cfg.budgetBytes then return AnaloStore_fail("budget")
    if not ctx.adapter.write(section, key, value) then return AnaloStore_fail("write")
    ctx.used = ctx.used + d
    return AnaloStore_ok()
end function

function AnaloStore_unset(ctx as Object, section as String, key as String) as Object
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    old = ctx.adapter.read(section, key)
    if old = invalid then return AnaloStore_ok()
    d = AnaloStore_entryCost(ctx, key, old)
    if ctx.adapter.keys(section).Count() = 1 then d = d + AnaloStore_sectionCost(ctx, section)
    ctx.adapter.delete(section, key)
    ctx.used = ctx.used - d
    return AnaloStore_ok()
end function

sub AnaloStore_dropSection(ctx as Object, section as String)
    adapter = ctx.adapter
    keys = adapter.keys(section)
    if keys.Count() = 0 then return
    freed = AnaloStore_sectionCost(ctx, section)
    for each key in keys
        value = adapter.read(section, key)
        if value = invalid then value = ""
        freed = freed + AnaloStore_entryCost(ctx, key, value)
    end for
    adapter.deleteSection(section)
    ctx.used = ctx.used - freed
end sub

' Makes the pending writes durable. Call once at the end of each logical write.
function AnaloStore_commit(ctx as Object) as Object
    if not ctx.adapter.flush() then return AnaloStore_fail("flush")
    return AnaloStore_ok()
end function

function AnaloStore_readString(ctx as Object, section as String, key as String) as String
    v = ctx.adapter.read(section, key)
    if v = invalid then return ""
    return v
end function

' ---- budget API ------------------------------------------------------------------------------------------

' {usedBytes, budgetBytes, freeBytes, percent, level} with level "ok" | "warn" | "full".
' Estimates are uncompressed, so they overstate what the platform counts (zlib-compressed, 32 KB).
function AnaloStore_budgetUsage() as Object
    ctx = m.ctx
    budget = ctx.cfg.budgetBytes
    used = ctx.used
    free = budget - used
    if free < 0 then free = 0
    pct = 0
    if budget > 0 then pct = Int((used * 100) / budget)
    level = "ok"
    if used >= budget
        level = "full"
    else if pct >= ctx.cfg.warnPercent
        level = "warn"
    end if
    return { usedBytes: used, budgetBytes: budget, freeBytes: free, percent: pct, level: level }
end function

function AnaloStore_budgetRecount() as Object
    AnaloStore_recount(m.ctx)
    return m.usage()
end function
