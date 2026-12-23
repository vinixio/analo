' ANALO catalog core: loads, caches and serves the household catalog for Roku. Plain BrightScript and port-driven (no
' SceneGraph, no globals), so it runs inside a Task and in the host tests with a fake HTTP port.
' Source of truth: Android core/providers (XtreamClient, XtreamVod, XtreamSeries, M3uParser, CatalogImporter) and
' core/domain CatalogLayout; docs/ROKU.md section 3 ("Catalog volume"). Read functions are in CatalogReads.brs.
'
' PORTS passed to load():
'     source:  { get() as Dynamic }     the saved source: {type:"xtream", server, username, password} or {type:"m3u", url}
'     http:    the HTTP port of HttpCore.brs
'     layout:  { get() as Dynamic }     optional; returns a layout (CatalogLayout.brs) or invalid
'     nowSec:  function() as Integer    wall clock in epoch seconds (snapshot age)
'
' HOW IT LOADS (Xtream)
'   1. the live category list (get_live_categories); movies and series lists when first needed;
'   2. the streams of ONE category per request (get_live_streams&category_id=N), on demand when the UI opens it
'      (request()) and in the background for the sections in config.backgroundSections, never more than
'      config.maxInFlight requests at a time; hidden categories are never fetched;
'   3. every response is mapped by XtreamMapper with the layout ingest filter, so records of hidden categories are never
'      stored; only compact records (id, number, name, epgId, logo) are kept. Live stream URLs are NOT stored: they are
'      rebuilt from the id on demand (resolveUrl). VOD locators (they need the container extension) are one shared map.
'   If a panel ignores category_id and answers with the whole catalog, that is detected (entries of other categories) and
'   the answer is used as the whole section, so nothing is fetched twice. A panel with no categories at all is
'   loaded as one whole list.
' HOW IT LOADS (M3U): one download to a file in tmp:/, parsed in line-aligned chunks by M3uParser, file deleted.
'
' MEMORY: items are stored once, in the category records. The layout view (items(), view()) returns arrays of references
' to the same records; only channels with a number override are copied. Nothing keeps a second list.
' State: "idle" | "loading" | "ready" | "error". isStale() is true while data comes from an expired snapshot that has
' not been refreshed yet. Single-threaded: the owner calls pump() in a loop.
'
' DEVIATIONS FROM ANDROID, deliberate: category order is the panel's category list order, not first-appearance order in
' the stream list; a category is listed before its streams are fetched (count -1) and disappears from categories()
' once loaded empty. The household layout order still wins over both.
'
' SECRETS: the source and the stream URLs contain credentials. Nothing here logs a URL; Http_log gets hosts only.

function Catalog_create(overrides = invalid as Dynamic) as Object
    cfg = Catalog_defaults()
    if overrides <> invalid then
        for each key in overrides
            cfg[key] = overrides[key]
        end for
    end if
    core = {
        cfg: cfg
        defs: Catalog_sectionDefs()
        state: "idle"
        error: invalid
        source: invalid
        sourceKey: ""
        layout: CatalogLayout_empty()
        ports: invalid
        http: invalid
        sections: {}
        locators: {}
        urgent: []
        background: []
        queued: {}
        inflight: {}
        inflightCount: 0
        stats: { requests: 0, maxInFlightSeen: 0, retries: 0 }
        refreshing: false
        truncated: false
        load: Catalog_load
        refresh: Catalog_refresh
        request: Catalog_request
        ensureSection: Catalog_ensureSection
        setLayout: Catalog_setLayout
        pump: Catalog_pump
        persist: Catalog_persist
        cancelAll: Catalog_cancelAll
        categories: Catalog_categories
        items: Catalog_items
        view: Catalog_view
        resolveUrl: Catalog_resolveUrl
        registerLocator: Catalog_registerLocator
        memory: Catalog_memory
        isStale: Catalog_isStale
        progress: Catalog_progress
    }
    core.locators.SetModeCaseSensitive()
    return core
end function

' ---- loading ------------------------------------------------------------------------------------------------------

sub Catalog_fail(core as Object, code as String)
    core.state = "error"
    core.error = { code: code, localeKey: Http_localeKey(code) }
end sub

sub Catalog_load(ports as Object)
    m.ports = ports
    m.http = ports.http
    m.state = "loading"
    m.error = invalid
    m.sections = {}
    m.locators = {}
    m.locators.SetModeCaseSensitive()
    m.urgent = []
    m.background = []
    m.queued = {}
    m.inflight = {}
    m.inflightCount = 0
    m.truncated = false
    src = ports.source.get()
    if not Catalog_validSource(src) then
        Catalog_fail(m, "invalidConfig")
        return
    end if
    m.source = src
    m.sourceKey = Snap_sourceKey(src)
    if ports.layout <> invalid then
        l = ports.layout.get()
        if l <> invalid then m.layout = l
    end if
    if src.type = "m3u" then
        Catalog_openSection(m, "live")
        Catalog_enqueue(m, { key: "m3u", type: "m3u", section: "live", cid: "" }, false)
        return
    end if
    sec = Catalog_openSection(m, "live")
    if sec.catsDone then
        ' Restored from a snapshot. A fresh one needs no list request; an expired one is served and refreshed.
        m.state = "ready"
        Catalog_afterSnapshot(m, sec)
    else
        Catalog_enqueue(m, Catalog_catsJob("live"), false)
    end if
end sub

sub Catalog_afterSnapshot(core as Object, sec as Object)
    if sec.restoredStale then
        if core.cfg.refreshStale then Catalog_enqueue(core, Catalog_catsJob(sec.key), false)
    else
        Catalog_queueCategoryJobs(core, sec)
    end if
end sub

function Catalog_validSource(src as Dynamic) as Boolean
    if Type(src) <> "roAssociativeArray" then return false
    if src.type = "xtream" then
        if not Catalog_isHttp(src.server) then return false
        if GetInterface(src.username, "ifString") = invalid or GetInterface(src.password, "ifString") = invalid then return false
        return src.username.Trim() <> "" and src.password <> ""
    else if src.type = "m3u" then
        return Catalog_isHttp(src.url)
    end if
    return false
end function

function Catalog_isHttp(v as Dynamic) as Boolean
    if GetInterface(v, "ifString") = invalid then return false
    return Providers_isHttpUrl(v.Trim())
end function

' Creates the section record and restores its snapshot when there is a usable one. Idempotent.
function Catalog_openSection(core as Object, key as String) as Object
    existing = core.sections[key]
    if existing <> invalid then return existing
    sec = {
        key: key
        def: core.defs[key]
        categories: []
        byId: {}
        fetchedAt: 0
        catsDone: false
        catsRequested: false
        restoredStale: false
        wholeLoaded: false
        mapper: invalid
        filter: CatalogLayout_ingestFilter(core.layout, key)
        error: invalid
        dirty: false
    }
    sec.byId.SetModeCaseSensitive()
    core.sections[key] = sec
    if core.source.type = "xtream" then
        snap = Snap_read(Snap_path(core.cfg.snapshotDir, key), core.sourceKey, key, core.cfg.chunkBytes)
        if snap <> invalid then
            if snap.categories.Count() > 0 then
                Catalog_setCategories(sec, snap.categories)
                sec.fetchedAt = snap.fetchedAt
                sec.catsDone = true
                age = core.ports.nowSec() - snap.fetchedAt
                if age > core.cfg.snapshotTtlSec or age < 0 then
                    sec.restoredStale = true
                    for each c in sec.categories
                        if c.loaded then
                            c.loaded = false
                            c.stale = true
                        end if
                    end for
                end if
                Catalog_dropHidden(core, sec)
            end if
        end if
    end if
    return sec
end function

sub Catalog_setCategories(sec as Object, categories as Object)
    sec.categories = categories
    sec.byId = {}
    sec.byId.SetModeCaseSensitive()
    for each c in categories
        sec.byId[c.id] = c
    end for
end sub

' Items of categories that the layout hides are not kept (they may have come from an older snapshot).
sub Catalog_dropHidden(core as Object, sec as Object)
    for each c in sec.categories
        if sec.filter.hidden.DoesExist(c.id) then
            c.items = []
            c.loaded = false
            c.stale = false
        end if
    end for
end sub

function Catalog_catsJob(sectionKey as String) as Object
    return { key: "cats|" + sectionKey, type: "cats", section: sectionKey, cid: "" }
end function

function Catalog_streamJob(sectionKey as String, c as Object) as Object
    return { key: "streams|" + sectionKey + "|" + c.cid, type: "streams", section: sectionKey, cid: c.cid }
end function

' ---- queue --------------------------------------------------------------------------------------------------------

sub Catalog_enqueue(core as Object, job as Object, urgent as Boolean)
    existing = core.queued[job.key]
    if existing <> invalid then
        if urgent and not existing.urgent then Catalog_promote(core, existing)
        return
    end if
    for each k in core.inflight
        if core.inflight[k].key = job.key then return
    end for
    job.attempts = 0
    job.urgent = urgent
    core.queued[job.key] = job
    if urgent then
        core.urgent.Push(job)
    else
        core.background.Push(job)
    end if
end sub

sub Catalog_promote(core as Object, job as Object)
    rest = []
    for each j in core.background
        if j.key <> job.key then rest.Push(j)
    end for
    core.background = rest
    job.urgent = true
    core.urgent.Push(job)
end sub

' Background jobs for every visible category that has no data yet, if the section is a background section (or the
' category holds stale data that should be replaced).
sub Catalog_queueCategoryJobs(core as Object, sec as Object)
    inBackground = false
    for each k in core.cfg.backgroundSections
        if k = sec.key then inBackground = true
    end for
    for each c in sec.categories
        if not c.loaded and not c.failed and not sec.filter.hidden.DoesExist(c.id) then
            if inBackground or c.stale then Catalog_enqueue(core, Catalog_streamJob(sec.key, c), false)
        end if
    end for
end sub

' Fetches one category now (before background work). Safe to call for a category that is loaded or loading.
' Returns "loaded", "queued" or "unknown".
function Catalog_request(sectionKey as String, categoryId as String) as String
    sec = m.sections[sectionKey]
    if sec = invalid then return "unknown"
    c = sec.byId[categoryId]
    if c = invalid then return "unknown"
    if c.loaded then return "loaded"
    if sec.filter.hidden.DoesExist(c.id) then return "unknown"
    c.failed = false
    c.error = invalid
    Catalog_enqueue(m, Catalog_streamJob(sectionKey, c), true)
    return "queued"
end function

' Makes sure the category list of a section (movies, series) is loaded or being loaded.
' Returns "ready", "loading" or "unknown".
function Catalog_ensureSection(sectionKey as String) as String
    if m.source = invalid or m.source.type <> "xtream" then return "unknown"
    if m.defs[sectionKey] = invalid then return "unknown"
    fresh = m.sections[sectionKey] = invalid
    sec = Catalog_openSection(m, sectionKey)
    if sec.catsDone then
        if fresh then Catalog_afterSnapshot(m, sec)
        return "ready"
    end if
    sec.catsRequested = true
    Catalog_enqueue(m, Catalog_catsJob(sectionKey), true)
    return "loading"
end function

sub Catalog_cancelAll()
    for each k in m.inflight
        job = m.inflight[k]
        m.http.cancel(job.reqId)
    end for
    m.inflight = {}
    m.inflightCount = 0
    m.urgent = []
    m.background = []
    m.queued = {}
end sub

' Re-fetches the category lists and every loaded category. Old data stays visible (stale) until replaced.
sub Catalog_refresh()
    if m.source = invalid then return
    m.refreshing = true
    if m.source.type = "m3u" then
        Catalog_enqueue(m, { key: "m3u", type: "m3u", section: "live", cid: "" }, false)
        return
    end if
    for each key in m.sections
        sec = m.sections[key]
        sec.mapper = invalid
        sec.wholeLoaded = false
        sec.restoredStale = true
        for each c in sec.categories
            if c.loaded then
                c.loaded = false
                c.stale = true
            end if
        end for
        Catalog_enqueue(m, Catalog_catsJob(key), false)
    end for
end sub

' Applies a new layout. Newly hidden categories release their items; newly visible ones are queued.
sub Catalog_setLayout(layout as Object)
    m.layout = layout
    for each key in m.sections
        sec = m.sections[key]
        sec.filter.hidden = layout[key].hiddenCategories
        sec.mapper = invalid
        Catalog_dropHidden(m, sec)
        sec.dirty = true
        if sec.catsDone and not sec.restoredStale then Catalog_queueCategoryJobs(m, sec)
    end for
end sub

' ---- pump ---------------------------------------------------------------------------------------------------------

' Starts queued requests (up to maxInFlight), waits up to waitMs for one to finish and processes it.
' Returns true while there is still work (requests in flight or queued); false when idle. When it goes idle, changed
' sections are written to the snapshot cache.
function Catalog_pump(waitMs as Integer) as Boolean
    Catalog_fill(m)
    if m.inflightCount > 0 then
        r = m.http.poll(waitMs)
        if r <> invalid then Catalog_onResult(m, r.id, r.result)
        Catalog_fill(m)
    end if
    busy = m.inflightCount > 0 or m.urgent.Count() > 0 or m.background.Count() > 0
    if not busy then
        m.refreshing = false
        m.persist()
    end if
    return busy
end function

sub Catalog_fill(core as Object)
    while core.inflightCount < core.cfg.maxInFlight
        job = invalid
        if core.urgent.Count() > 0 then
            job = core.urgent.Pop()
        else if core.background.Count() > 0 then
            job = core.background.Shift()
        end if
        if job = invalid then exit while
        req = Catalog_buildRequest(core, job)
        if req = invalid then
            core.queued.Delete(job.key)
        else
            id = core.http.begin(req)
            job.reqId = id
            core.inflight[Str(id).Trim()] = job
            core.inflightCount = core.inflightCount + 1
            core.stats.requests = core.stats.requests + 1
            if core.inflightCount > core.stats.maxInFlightSeen then core.stats.maxInFlightSeen = core.inflightCount
        end if
    end while
end sub

' Returns the HTTP request for a job, or invalid when the job is obsolete.
function Catalog_buildRequest(core as Object, job as Object) as Dynamic
    src = core.source
    cfg = core.cfg
    if job.type = "m3u" then
        return { url: src.url.Trim(), toFile: cfg.tmpDir + "analo_playlist.tmp", timeoutMs: cfg.playlistTimeoutMs, maxBytes: cfg.maxPlaylistBytes }
    end if
    sec = core.sections[job.section]
    if sec = invalid then return invalid
    def = sec.def
    if job.type = "cats" then
        return { url: Catalog_apiUrl(src, def.catAction, ""), timeoutMs: cfg.categoryListTimeoutMs, maxBytes: cfg.maxCategoryListBytes }
    end if
    if job.cid <> "" then
        c = sec.byId[def.catPrefix + job.cid]
        if c = invalid then return invalid
        if c.loaded or sec.filter.hidden.DoesExist(c.id) then return invalid
    else if sec.wholeLoaded then
        return invalid
    end if
    return { url: Catalog_apiUrl(src, def.streamAction, job.cid), toFile: cfg.tmpDir + "analo_" + job.section + "_" + Str(core.stats.requests).Trim() + ".tmp", timeoutMs: cfg.streamListTimeoutMs, maxBytes: cfg.maxStreamListBytes }
end function

' The URL contains the credentials: it exists only inside the request object and is never logged or stored.
function Catalog_apiUrl(src as Object, action as String, cid as String) as String
    base = src.server.Trim()
    while Right(base, 1) = "/"
        base = Left(base, Len(base) - 1)
    end while
    url = base + "/player_api.php?username=" + Providers_pathEncode(src.username) + "&password=" + Providers_pathEncode(src.password) + "&action=" + action
    if cid <> "" then url = url + "&category_id=" + Providers_pathEncode(cid)
    return url
end function

sub Catalog_onResult(core as Object, reqId as Integer, result as Object)
    key = Str(reqId).Trim()
    job = core.inflight[key]
    if job = invalid then return
    core.inflight.Delete(key)
    core.inflightCount = core.inflightCount - 1
    core.queued.Delete(job.key)
    if not result.ok then
        Catalog_jobFailed(core, job, result.code, result.host)
        return
    end if
    if job.type = "m3u" then
        Catalog_onPlaylist(core, job, result)
        return
    end if
    parsed = Http_readJson(result, 0)
    if not parsed.ok then
        Catalog_jobFailed(core, job, parsed.code, result.host)
        return
    end if
    ' Android: an answer that is not an array (rejected credentials) is Unauthorized.
    if Type(parsed.json) <> "roArray" then
        Catalog_jobFailed(core, job, "unauthorized", result.host)
        return
    end if
    if job.type = "cats" then
        Catalog_onCategories(core, job, parsed.json)
    else
        Catalog_onStreams(core, job, parsed.json)
    end if
end sub

sub Catalog_jobFailed(core as Object, job as Object, code as String, host as String)
    retriable = code = "timeout" or code = "network" or code = "server" or code = "tooManyRequests"
    if retriable and job.attempts < core.cfg.retries then
        job.attempts = job.attempts + 1
        core.stats.retries = core.stats.retries + 1
        core.queued[job.key] = job
        if job.urgent then
            core.urgent.Push(job)
        else
            core.background.Push(job)
        end if
        return
    end if
    Http_log("job failed " + job.type, host, code)
    err = { code: code, localeKey: Http_localeKey(code) }
    sec = core.sections[job.section]
    if job.type = "streams" and job.cid <> "" and sec <> invalid then
        c = sec.byId[sec.def.catPrefix + job.cid]
        if c <> invalid then
            c.failed = true
            c.error = err
        end if
        return
    end if
    ' A section list that fails keeps whatever was restored. Only a live failure with nothing to show is fatal; movies
    ' and series failures never fail the live catalog (Android imports VOD and series on their own).
    if sec <> invalid then sec.error = err
    if job.section = "live" and core.state <> "ready" then
        core.state = "error"
        core.error = err
    end if
end sub

' ---- Xtream category lists and streams ----------------------------------------------------------------------------

sub Catalog_onCategories(core as Object, job as Object, json as Object)
    sec = core.sections[job.section]
    prefix = sec.def.catPrefix
    old = sec.byId
    fresh = []
    seen = {}
    seen.SetModeCaseSensitive()
    for each entry in json
        if Type(entry) = "roAssociativeArray" then
            cid = Providers_jsonText(entry.category_id)
            if cid = invalid then cid = ""
            name = Providers_jsonText(entry.category_name)
            if name = invalid then name = ""
            if not seen.DoesExist(cid) then
                seen[cid] = true
                if name.Trim() = "" then name = "Uncategorized"
                rec = { id: prefix + cid, cid: cid, name: name, loaded: false, stale: false, failed: false, error: invalid, items: [] }
                prev = old[rec.id]
                if prev <> invalid then
                    ' Keep what is already known until the refresh replaces it.
                    rec.items = prev.items
                    rec.loaded = prev.loaded
                    rec.stale = prev.stale and not prev.loaded
                end if
                fresh.Push(rec)
            end if
        end if
    end for
    Catalog_setCategories(sec, fresh)
    sec.fetchedAt = core.ports.nowSec()
    sec.catsDone = true
    sec.catsRequested = true
    sec.mapper = invalid
    sec.dirty = true
    Catalog_dropHidden(core, sec)
    if fresh.Count() = 0 then
        ' No categories at all: load the whole stream list once and build the categories from it.
        Catalog_enqueue(core, { key: "streams|" + sec.key + "|", type: "streams", section: sec.key, cid: "" }, true)
    else
        Catalog_queueCategoryJobs(core, sec)
    end if
    if job.section = "live" then
        if core.state = "loading" and fresh.Count() > 0 then core.state = "ready"
        ' Movies and series are queued after live, and only when they are background sections.
        for each k in core.cfg.backgroundSections
            if k <> "live" then core.ensureSection(k)
        end for
    end if
end sub

' Lazily creates the section's mapper from the known category names. Movies map locators into the shared map.
function Catalog_mapper(core as Object, sec as Object) as Object
    if sec.mapper <> invalid then return sec.mapper
    names = []
    for each c in sec.categories
        names.Push({ category_id: c.cid, category_name: c.name })
    end for
    options = sec.filter
    if sec.key = "movies" then options.endpoint = { server: core.source.server, username: core.source.username, password: core.source.password }
    mapper = Xtream_createMapper(sec.def.mapperKind, names, options)
    if sec.key = "movies" then mapper.locators = core.locators
    sec.mapper = mapper
    return mapper
end function

sub Catalog_onStreams(core as Object, job as Object, json as Object)
    sec = core.sections[job.section]
    ' A whole-section answer was already adopted (a panel that ignores category_id): later answers repeat it.
    if sec.wholeLoaded and job.cid <> "" then return
    mapper = Catalog_mapper(core, sec)
    foreign = false
    if job.cid <> "" then
        for each entry in json
            if Type(entry) = "roAssociativeArray" then
                cid = Providers_jsonText(entry.category_id)
                if cid = invalid then cid = ""
                if cid <> job.cid then
                    foreign = true
                    exit for
                end if
            end if
        end for
    end if
    mapper.addStreams(json)
    sec.dirty = true
    if job.cid = "" or foreign then
        Catalog_adoptWhole(core, sec, mapper, job.cid = "")
        return
    end if
    c = sec.byId[sec.def.catPrefix + job.cid]
    if c = invalid then return
    group = mapper.groups[job.cid]
    c.items = []
    if group <> invalid then
        if group.visible then c.items = group.items
    end if
    c.loaded = true
    c.stale = false
    c.failed = false
    c.error = invalid
    Catalog_settle(sec)
end sub

' The answer covered the whole section (no category list, or a panel that ignores category_id): every category is
' complete now, and the per-category requests still queued are dropped.
sub Catalog_adoptWhole(core as Object, sec as Object, mapper as Object, buildCategories as Boolean)
    sec.wholeLoaded = true
    if buildCategories then
        fresh = []
        for each cid in mapper.groupOrder
            g = mapper.groups[cid]
            fresh.Push({ id: g.id, cid: cid, name: g.name, loaded: false, stale: false, failed: false, error: invalid, items: [] })
        end for
        Catalog_setCategories(sec, fresh)
        if fresh.Count() = 0 and sec.key = "live" and core.state = "loading" then Catalog_fail(core, "empty")
    end if
    for each c in sec.categories
        g = mapper.groups[c.cid]
        c.items = []
        if g <> invalid then
            if g.visible then c.items = g.items
        end if
        c.loaded = not sec.filter.hidden.DoesExist(c.id)
        c.stale = false
        c.failed = false
        c.error = invalid
    end for
    Catalog_dropQueued(core, sec.key)
    if sec.key = "live" and core.state = "loading" then core.state = "ready"
    Catalog_settle(sec)
end sub

sub Catalog_dropQueued(core as Object, sectionKey as String)
    keep = []
    for each j in core.background
        if j.type = "streams" and j.section = sectionKey then
            core.queued.Delete(j.key)
        else
            keep.Push(j)
        end if
    end for
    core.background = keep
    keep = []
    for each j in core.urgent
        if j.type = "streams" and j.section = sectionKey then
            core.queued.Delete(j.key)
        else
            keep.Push(j)
        end if
    end for
    core.urgent = keep
end sub

' Clears the section's expired-snapshot marker once nothing stale is left.
sub Catalog_settle(sec as Object)
    for each c in sec.categories
        if c.stale then return
    end for
    sec.restoredStale = false
end sub

' ---- M3U ----------------------------------------------------------------------------------------------------------

sub Catalog_onPlaylist(core as Object, job as Object, result as Object)
    parser = M3uParser_create(CatalogLayout_ingestFilter(core.layout, "live"))
    r = Lines_feedFile(result.file, core.cfg.chunkBytes, parser)
    CreateObject("roFileSystem").Delete(result.file)
    if not r.ok then
        Catalog_jobFailed(core, job, "malformed", result.host)
        return
    end if
    parsed = parser.finish()
    ' Android: a playlist without channels is Empty. (A playlist where the layout hides everything is not.)
    if parsed.categories.Count() = 0 and parsed.channelCount = 0 then
        Http_log("playlist empty", result.host, "empty")
        if core.state <> "ready" then Catalog_fail(core, "empty")
        return
    end if
    sec = core.sections["live"]
    cats = []
    for each c in parsed.categories
        cats.Push({ id: c.id, cid: c.id, name: c.name, loaded: true, stale: false, failed: false, error: invalid, items: c.channels })
    end for
    Catalog_setCategories(sec, cats)
    sec.catsDone = true
    sec.fetchedAt = core.ports.nowSec()
    sec.dirty = false
    core.locators = parsed.locators
    core.truncated = parsed.truncated
    core.state = "ready"
    core.error = invalid
end sub

' ---- snapshot -----------------------------------------------------------------------------------------------------

' Writes changed Xtream sections to the snapshot cache. M3U is never cached: its stream URLs carry secrets and live in
' the playlist, so it is downloaded again.
sub Catalog_persist()
    if m.source = invalid or m.source.type <> "xtream" then return
    for each key in m.sections
        sec = m.sections[key]
        if sec.dirty and sec.catsDone then
            if Snap_write(Snap_path(m.cfg.snapshotDir, key), m.sourceKey, sec) then sec.dirty = false
        end if
    end for
end sub
