' ANALO app services over the Registry store. Used by components that cannot receive function-valued fields (SceneGraph
' fields hold data only): each component builds what it needs from here. No function in this file prints.

' Player ports for PlayerController and the progress checkpoints: { load(profileId, contentId), save(record), nowMs() }.
function AnaloApp_playerPorts() as object
    store = AnaloStore_open(AnaloStore_createRegistryAdapter())
    ports = { store: store }
    ports.load = function(profileId as dynamic, contentId as dynamic) as dynamic
        if profileId = invalid or contentId = invalid then return invalid
        return m.store.progress.get(profileId, contentId)
    end function
    ports.save = function(record as object) as void
        if record = invalid then return
        rec = { contentId: record.contentId, positionMs: record.positionMs, maxPositionMs: record.maxPositionMs, durationMs: record.durationMs, status: record.status, lastPlayedAt: record.lastPlayedAt, hidden: record.hidden }
        m.store.progress.put(record.profileId, rec)
    end function
    ports.nowMs = function() as dynamic
        return Analo_AdminSecurity_wallClockMs()
    end function
    return ports
end function

' ---- language (device preference, not tied to a profile) -------------------------------------------------------------
' Own small Registry section "analo_ui" (a few bytes; not part of the store budget, which counts "a_" sections only).

function AnaloApp_languageGet() as dynamic
    sec = CreateObject("roRegistrySection", "analo_ui")
    if not sec.Exists("language") then return invalid
    v = sec.Read("language")
    if v = "en" or v = "es" then return v
    return invalid
end function

function AnaloApp_languageSet(code as string) as boolean
    if code <> "en" and code <> "es" then return false
    sec = CreateObject("roRegistrySection", "analo_ui")
    sec.Write("language", code)
    return sec.Flush()
end function

' "en" | "es" -> the locale folder name.
function AnaloApp_localeFor(code as string) as string
    if code = "es" then return "es_ES"
    return "en_US"
end function

' ---- profile state read by the scene ---------------------------------------------------------------------------------

' Makes sure at least one profile exists (Android creates a default Administrator named "Admin"). Returns the list.
function AnaloApp_ensureProfiles(store as object) as object
    list = store.profiles.list()
    if list.Count() = 0 then
        store.profiles.save({ id: Analo_ProfileManager_newId(), name: "Admin", role: "Administrator", avatar: 0, startScreen: "Live" })
        list = store.profiles.list()
    end if
    return list
end function
