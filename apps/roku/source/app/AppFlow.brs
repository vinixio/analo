' ANALO app flow: decisions and data shaping for the root scene. Pure BrightScript (no SceneGraph, no Registry, no
' network), so the host tests drive it directly. The scene (components/scenes/AppScene) only wires it to nodes.

' ---- startup ------------------------------------------------------------------------------------------------------

' First screen after the welcome: no stored source -> the no-source screen, otherwise the startup profile picker.
function AppFlow_entry(hasSource as boolean) as string
    if hasSource then return "picker"
    return "noSource"
end function

' Android asks for the PIN when an Administrator profile is chosen while the administrator PIN is set.
function AppFlow_pinRequired(profile as dynamic, pinSet as boolean) as boolean
    if not Analo_Type_isMap(profile) then return false
    return pinSet and profile.role = "Administrator"
end function

' The stack after a profile was chosen. Live is its own root (BACK there is the single Exit dialog, ADR 013 A); Movies and
' Series sit on the Home hub so BACK returns to it.
function AppFlow_startStack(profile as dynamic) as object
    key = Analo_Home_startKey(profile.startScreen)
    if key = "live" then return ["live"]
    return ["home", key]
end function

' Extra Home destinations after Live, Movies and Series: Settings for administrators only, Profiles for everyone.
function AppFlow_homeExtras(profile as dynamic) as object
    out = []
    if Analo_Type_isMap(profile) and profile.role = "Administrator" then out.Push({ id: "settings", textKey: "nav_settings" })
    out.Push({ id: "profiles", textKey: "menu_profiles" })
    return out
end function

' Quick-menu destinations on live TV (Roku has no guide yet, so it is not offered). Settings for administrators only.
function AppFlow_liveMenuIds(profile as dynamic) as object
    out = ["home", "movies", "series", "live"]
    if Analo_Type_isMap(profile) and profile.role = "Administrator" then out.Push("settings")
    return out
end function

' ---- loading states -----------------------------------------------------------------------------------------------

' "loading" | "error" | "empty" | "ready" for a catalog section. state is the repository state ("idle", "loading", "ready",
' "error"); hasData is true when at least one authorized item exists; pending is true while categories still load.
function AppFlow_viewState(state as string, hasData as boolean, pending as boolean) as string
    if hasData then return "ready"
    if state = "error" then return "error"
    if state = "idle" or state = "loading" or pending then return "loading"
    return "empty"
end function

' Android string key for a repository error ({ code, localeKey } or invalid).
function AppFlow_errorKey(err as dynamic) as string
    if Analo_Type_isMap(err) then
        if Analo_Type_isString(err.localeKey) and err.localeKey <> "" then return err.localeKey
    end if
    return "error_network"
end function

' ---- data shaping (authorization happens here, before any data reaches a screen) ----------------------------------------

' Live categories for LiveScreen: authorized, channels numbered (a channel without a number gets the nextNumber free one).
function AppFlow_liveCategories(profile as dynamic, policy as dynamic, summaries as dynamic, itemsByCategory as dynamic) as object
    raw = []
    if Analo_Type_isArray(summaries) and Analo_Type_isMap(itemsByCategory) then
        for each s in summaries
            list = itemsByCategory[s.id]
            if Analo_Type_isArray(list) then raw.Push({ id: s.id, name: s.name, channels: list })
        end for
    end if
    ' Numbers are assigned on the whole catalog before authorization, so a channel keeps its number whichever profile looks.
    used = {}
    for each c in raw
        for each ch in c.channels
            if Analo_Type_isNumber(ch.number) then used[Str(ch.number).Trim()] = true
        end for
    end for
    nextNumber = 1
    for each c in raw
        numbered = []
        for each ch in c.channels
            copy = { id: ch.id, name: ch.name, logo: ch.logo, epgId: ch.epgId, number: ch.number }
            if not Analo_Type_isNumber(copy.number) then
                while used[Str(nextNumber).Trim()] = true
                    nextNumber = nextNumber + 1
                end while
                copy.number = nextNumber
                used[Str(nextNumber).Trim()] = true
            end if
            numbered.Push(copy)
        end for
        c.channels = numbered
    end for
    return Analo_Authorization_filter(profile, policy, raw)
end function

' VOD categories for VodBrowseScreen ({ id, name, items }), authorized.
function AppFlow_vodCategories(profile as dynamic, policy as dynamic, summaries as dynamic, itemsByCategory as dynamic) as object
    raw = []
    if Analo_Type_isArray(summaries) and Analo_Type_isMap(itemsByCategory) then
        for each s in summaries
            list = itemsByCategory[s.id]
            if Analo_Type_isArray(list) then raw.Push({ id: s.id, name: s.name, items: list })
        end for
    end if
    return Analo_Authorization_filterItems(profile, policy, raw, "items")
end function

' Items the Home screen needs to resolve favorites and Continue watching, plus the section availability. wantedIds are the
' favorite and progress ids; only those items are copied, so a large catalog is not duplicated.
function AppFlow_homeCatalog(wantedIds as object, live as dynamic, movies as dynamic, series as dynamic) as object
    want = CreateObject("roAssociativeArray")
    want.setModeCaseSensitive()
    for each id in wantedIds
        want[id] = true
    end for
    out = []
    if Analo_Type_isArray(live) then
        for each c in live
            for each ch in c.channels
                if want[ch.id] = true then out.Push({ id: ch.id, title: ch.name, kind: "live", posterUrl: ch.logo, durationMs: invalid })
            end for
        end for
    end if
    if Analo_Type_isArray(movies) then
        for each c in movies
            for each it in c.items
                if want[it.id] = true then out.Push({ id: it.id, title: it.title, kind: "movie", posterUrl: it.artwork, durationMs: it.durationMs })
            end for
        end for
    end if
    if Analo_Type_isArray(series) then
        for each c in series
            for each it in c.items
                if want[it.id] = true then out.Push({ id: it.id, title: it.title, kind: "series", posterUrl: it.artwork, durationMs: invalid })
            end for
        end for
    end if
    return out
end function

' Whether the Home needs movie and series metadata (a favorite or progress record of a non-live item exists).
function AppFlow_needsVodMetadata(favoriteIds as dynamic, progress as dynamic) as boolean
    if Analo_Type_isArray(favoriteIds) then
        for each id in favoriteIds
            if Left(id, 8) <> "xt:live:" and Left(id, 4) <> "m3u:" then return true
        end for
    end if
    if Analo_Type_isArray(progress) then
        for each r in progress
            if Left(r.contentId, 8) <> "xt:live:" and Left(r.contentId, 4) <> "m3u:" then return true
        end for
    end if
    return false
end function

' Stream URLs and credentials are secrets: a safe label for logs and diagnostics (never a URL).
function AppFlow_safeLabel(contentId as string) as string
    return contentId
end function
