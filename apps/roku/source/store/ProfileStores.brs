' ANALO Roku store: profiles, parental policy, favorites, media preferences (stream S3).
' Methods are called as store.profiles.list(), etc. They only persist; domain rules (authorization, normalizing
' names, who may edit) live elsewhere. Nothing here logs.

' ---- profiles --------------------------------------------------------------------------------------------
' Encoding of key "pl" in section a_m: records joined by ";", fields joined by "|":
'   <id>|<escaped name>|<role A/S/G/C>|<avatar>|<start L/M/S>
' About 60 bytes per profile with a UUID id.

function AnaloStore_roleCodes() as Object
    return [["Administrator", "A"], ["Standard", "S"], ["Guest", "G"], ["Child", "C"]]
end function

function AnaloStore_startCodes() as Object
    return [["Live", "L"], ["Movies", "M"], ["Series", "S"]]
end function

function AnaloStore_codeFor(table as Object, name as Dynamic) as String
    for each row in table
        if row[0] = name then return row[1]
    end for
    return ""
end function

function AnaloStore_nameFor(table as Object, code as String) as String
    for each row in table
        if row[1] = code then return row[0]
    end for
    return ""
end function

function AnaloStore_readProfiles(ctx as Object) as Object
    out = []
    raw = AnaloStore_readString(ctx, AnaloStore_metaSection(), "pl")
    for each rec in AnaloStore_split(raw, ";")
        f = AnaloStore_split(rec, "|")
        if f.Count() = 5
            role = AnaloStore_nameFor(AnaloStore_roleCodes(), f[2])
            start = AnaloStore_nameFor(AnaloStore_startCodes(), f[4])
            avatar = AnaloStore_parseNum(f[3])
            if AnaloStore_validProfileId(f[0]) and role <> "" and start <> "" and avatar <> invalid
                out.Push({ id: f[0], name: AnaloStore_unescape(f[1]), role: role, avatar: avatar, startScreen: start })
            end if
        end if
    end for
    return out
end function

function AnaloStore_writeProfiles(ctx as Object, profiles as Object) as Object
    recs = []
    for each p in profiles
        recs.Push(p.id + "|" + AnaloStore_escape(p.name) + "|" + AnaloStore_codeFor(AnaloStore_roleCodes(), p.role) + "|" + AnaloStore_numStr(p.avatar) + "|" + AnaloStore_codeFor(AnaloStore_startCodes(), p.startScreen))
    end for
    r = AnaloStore_set(ctx, AnaloStore_metaSection(), "pl", AnaloStore_join(recs, ";"))
    if not r.ok then return r
    return AnaloStore_commit(ctx)
end function

' Array of {id, name, role, avatar, startScreen}, in stored order. Malformed records are skipped.
function AnaloStore_profilesList() as Object
    return AnaloStore_readProfiles(m.ctx)
end function

function AnaloStore_profilesGet(id as String) as Dynamic
    for each p in AnaloStore_readProfiles(m.ctx)
        if p.id = id then return p
    end for
    return invalid
end function

' Insert or replace by id. role is "Administrator"|"Standard"|"Guest"|"Child"; startScreen "Live"|"Movies"|"Series".
function AnaloStore_profilesSave(profile as Object) as Object
    ctx = m.ctx
    if not AnaloStore_validProfileId(profile.id) then return AnaloStore_fail("invalid")
    if Type(profile.name) <> "String" and Type(profile.name) <> "roString" then return AnaloStore_fail("invalid")
    if AnaloStore_codeFor(AnaloStore_roleCodes(), profile.role) = "" then return AnaloStore_fail("invalid")
    if AnaloStore_codeFor(AnaloStore_startCodes(), profile.startScreen) = "" then return AnaloStore_fail("invalid")
    if AnaloStore_numStr(profile.avatar) = "" then return AnaloStore_fail("invalid")
    list = AnaloStore_readProfiles(ctx)
    entry = { id: profile.id, name: profile.name, role: profile.role, avatar: profile.avatar, startScreen: profile.startScreen }
    replaced = false
    for i = 0 to list.Count() - 1
        if list[i].id = entry.id
            list[i] = entry
            replaced = true
        end if
    end for
    if not replaced
        if list.Count() >= ctx.cfg.maxProfiles then return AnaloStore_fail("limit")
        list.Push(entry)
    end if
    return AnaloStore_writeProfiles(ctx, list)
end function

' Removes the profile and ALL of its data (policy, favorites, preferences, progress).
function AnaloStore_profilesRemove(id as String) as Object
    ctx = m.ctx
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    if not AnaloStore_validProfileId(id) then return AnaloStore_fail("invalid")
    list = AnaloStore_readProfiles(ctx)
    kept = []
    for each p in list
        if p.id <> id then kept.Push(p)
    end for
    AnaloStore_dropSection(ctx, AnaloStore_profileSection(id))
    AnaloStore_dropSection(ctx, AnaloStore_progressSection(id))
    return AnaloStore_writeProfiles(ctx, kept)
end function

' ---- parental policy -------------------------------------------------------------------------------------
' Keys "pa" (allowed) and "pd" (denied) in a_p_<id>: packed content ids joined by ",".
' A write that does not fit is REFUSED, never truncated: a half-saved deny list would be a safety bug.

function AnaloStore_validIdArray(ids as Dynamic) as Boolean
    if Type(ids) <> "roArray" then return false
    for each id in ids
        if not AnaloStore_validContentId(id) then return false
    end for
    return true
end function

' Deduplicates keeping the first occurrence (order preserved).
function AnaloStore_dedupe(ids as Object) as Object
    seen = {}
    out = []
    for each id in ids
        k = AnaloStore_packId(id)
        if not seen.DoesExist(k)
            seen[k] = true
            out.Push(id)
        end if
    end for
    return out
end function

function AnaloStore_policyGet(profileId as String) as Object
    sec = AnaloStore_profileSection(profileId)
    return {
        allowed: AnaloStore_unpackIdList(AnaloStore_readString(m.ctx, sec, "pa")),
        denied: AnaloStore_unpackIdList(AnaloStore_readString(m.ctx, sec, "pd"))
    }
end function

function AnaloStore_policySet(profileId as String, allowed as Object, denied as Object) as Object
    ctx = m.ctx
    if not AnaloStore_validProfileId(profileId) then return AnaloStore_fail("invalid")
    if not AnaloStore_validIdArray(allowed) or not AnaloStore_validIdArray(denied) then return AnaloStore_fail("invalid")
    sec = AnaloStore_profileSection(profileId)
    a = AnaloStore_packIdList(AnaloStore_dedupe(allowed))
    d = AnaloStore_packIdList(AnaloStore_dedupe(denied))
    ' Check the combined growth first, so both keys are written or neither is.
    dA = AnaloStore_delta(ctx, sec, "pa", a)
    dD = AnaloStore_delta(ctx, sec, "pd", d)
    if dA + dD > 0 and ctx.used + dA + dD > ctx.cfg.budgetBytes then return AnaloStore_fail("budget")
    ' Write the key that grows least first, so a shrinking update is never blocked by the other key.
    first = "pa"
    firstValue = a
    second = "pd"
    secondValue = d
    if dA > dD
        first = "pd"
        firstValue = d
        second = "pa"
        secondValue = a
    end if
    r = AnaloStore_set(ctx, sec, first, firstValue)
    if not r.ok then return r
    r = AnaloStore_set(ctx, sec, second, secondValue)
    if not r.ok then return r
    return AnaloStore_commit(ctx)
end function

' ---- favorites -------------------------------------------------------------------------------------------
' Key "fv" in a_p_<id>: packed content ids joined by ",", newest first, at most cfg.maxFavorites (500).

function AnaloStore_favoritesGet(profileId as String) as Object
    return AnaloStore_unpackIdList(AnaloStore_readString(m.ctx, AnaloStore_profileSection(profileId), "fv"))
end function

' Replaces the list (used when applying sync). Longer lists are cut to the newest maxFavorites, as Android does.
function AnaloStore_favoritesSet(profileId as String, ids as Object) as Object
    ctx = m.ctx
    if not AnaloStore_validProfileId(profileId) then return AnaloStore_fail("invalid")
    if not AnaloStore_validIdArray(ids) then return AnaloStore_fail("invalid")
    list = AnaloStore_dedupe(ids)
    while list.Count() > ctx.cfg.maxFavorites
        list.Pop()
    end while
    r = AnaloStore_set(ctx, AnaloStore_profileSection(profileId), "fv", AnaloStore_packIdList(list))
    if not r.ok then return r
    return AnaloStore_commit(ctx)
end function

' Adds as newest, or removes when present. Result also has "favorite" (true when it is now a favorite).
' When the list is already at the maximum the oldest favorite drops off (Android behavior).
function AnaloStore_favoritesToggle(profileId as String, contentId as String) as Object
    if not AnaloStore_validContentId(contentId) then return AnaloStore_fail("invalid")
    current = m.get(profileId)
    updated = []
    found = false
    for each id in current
        if id = contentId
            found = true
        else
            updated.Push(id)
        end if
    end for
    if not found
        updated.Unshift(contentId)
    end if
    r = m.set(profileId, updated)
    r.favorite = not found
    return r
end function

' ---- media preferences -----------------------------------------------------------------------------------
' Key "mp" in a_p_<id>: "<audio>|<subtitle>", language code or empty (audio empty = device default,
' subtitle empty = off). Codes are 2 or 3 lowercase letters (en, es offered today).

function AnaloStore_validLang(v as Dynamic) as Boolean
    if v = invalid then return true
    if Type(v) <> "String" and Type(v) <> "roString" then return false
    return CreateObject("roRegex", "^[a-z]{2,3}$", "").IsMatch(v)
end function

function AnaloStore_langOut(v as Dynamic) as String
    if v = invalid then return ""
    return v
end function

function AnaloStore_mediaGet(profileId as String) as Object
    raw = AnaloStore_readString(m.ctx, AnaloStore_profileSection(profileId), "mp")
    f = AnaloStore_split(raw, "|")
    out = { audioLanguage: invalid, subtitleLanguage: invalid }
    if f.Count() = 2
        if AnaloStore_validLang(f[0]) and f[0] <> "" then out.audioLanguage = f[0]
        if AnaloStore_validLang(f[1]) and f[1] <> "" then out.subtitleLanguage = f[1]
    end if
    return out
end function

function AnaloStore_mediaSet(profileId as String, prefs as Object) as Object
    ctx = m.ctx
    if not AnaloStore_validProfileId(profileId) then return AnaloStore_fail("invalid")
    if not AnaloStore_validLang(prefs.audioLanguage) or not AnaloStore_validLang(prefs.subtitleLanguage) then return AnaloStore_fail("invalid")
    r = AnaloStore_set(ctx, AnaloStore_profileSection(profileId), "mp", AnaloStore_langOut(prefs.audioLanguage) + "|" + AnaloStore_langOut(prefs.subtitleLanguage))
    if not r.ok then return r
    return AnaloStore_commit(ctx)
end function
