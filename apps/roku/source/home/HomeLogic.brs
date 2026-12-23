' ANALO home: pure logic for the home screen (Analo_Home_*). No SceneGraph, registry or network calls, so it runs in the
' host test runner. Depends on source/domain (types, authorization, progress, favorites).
'
' Source of truth is Android:
'   * Continue Watching: core/domain ContinueWatching.list = visible (ProgressRules.shouldShowInContinueWatching),
'     authorized, most recent first (lastPlayedAt). AnalogViewModel.refreshContinue drops records whose content is not in
'     the catalog (mapNotNull). Removing a card sets hidden (ProgressActions.removeFromContinueWatching).
'   * Start screen: AnalogViewModel.startDestination (Live | Movies | Series, default Live) and the start-up gate
'     (an Administrator profile opens the profile picker first, INTERACTION.md "Start-up profile picker").
' Android has no separate "home" screen: its Movies and Series screens carry the Continue Watching shelf. The Roku
' home gathers the shelves in one place (ROKU.md plan), so the shelf layout is a Roku decision, the rules are Android's.
'
' Shapes (plain associative arrays):
'   progress record  { contentId, positionMs, maxPositionMs, durationMs, status, hidden, lastPlayedAt }
'   catalog item     { id, title, kind: "live"|"movie"|"episode"|"series", posterUrl, seriesId (episodes), durationMs }
'   profile          { id, role, startScreen: "Live"|"Movies"|"Series" }
'   policy           { allowed: [ids], denied: [ids] }

' Upper bounds for low-end devices: a shelf never renders more cards than this, whatever the store holds.
function Analo_Home_maxShelfItems() as integer
    return 20
end function

' ---- start screen -------------------------------------------------------------------------------------------------

' "live" | "movies" | "series" for a stored start screen. Unknown or missing values fall back to Live, like Android
' (StartScreen.valueOf failure -> StartScreen.Live). The store codec writes one letter (L/M/S); both spellings are read.
function Analo_Home_startKey(startScreen as dynamic) as string
    if not Analo_Type_isString(startScreen) then return "live"
    s = LCase(startScreen)
    if s = "movies" or s = "m" then return "movies"
    if s = "series" or s = "s" then return "series"
    return "live"
end function

' Where a profile opens. available is optional: { live, movies, series } booleans saying whether that section has
' authorized content. Android always opens the chosen section, even when it is empty (the section shows its own empty
' state). When available is given and the chosen section has nothing, this falls through Live, Movies, Series to the
' first section that has content, so the viewer does not land on a dead end. That fallback is a Roku addition.
function Analo_Home_startDestination(profile as dynamic, available as dynamic) as string
    preferred = "live"
    if Analo_Type_isMap(profile) then preferred = Analo_Home_startKey(profile.startScreen)
    if not Analo_Type_isMap(available) then return preferred
    if available[preferred] = true then return preferred
    for each key in ["live", "movies", "series"]
        if available[key] = true then return key
    end for
    return preferred
end function

' First destination of a session. At start-up an Administrator profile opens the profile picker ("profiles") instead of
' its start screen, like Android's start-up gate; every other profile opens its start screen. After the viewer picked a
' profile (startup = false) the start screen is used for every role.
function Analo_Home_route(profile as dynamic, available as dynamic, startup as boolean) as string
    if startup and Analo_Type_isMap(profile) and profile.role = "Administrator" then return "profiles"
    return Analo_Home_startDestination(profile, available)
end function

' ---- catalog index ------------------------------------------------------------------------------------------------

' Case-sensitive id -> item map (ids are case-sensitive opaque strings).
function Analo_Home_indexCatalog(items as dynamic) as object
    index = CreateObject("roAssociativeArray")
    index.setModeCaseSensitive()
    if Analo_Type_isArray(items) then
        for each item in items
            if Analo_Type_isMap(item) and Analo_Type_isString(item.id) then
                if not index.doesExist(item.id) then index[item.id] = item
            end if
        end for
    end if
    return index
end function

' ---- Continue Watching --------------------------------------------------------------------------------------------

' 0..100, or -1 when the duration is unknown (no bar is drawn then).
function Analo_Home_percent(progress as dynamic, durationMs as dynamic) as integer
    if not Analo_Type_isMap(progress) then return -1
    duration = durationMs
    if not Analo_Type_isNumber(duration) then duration = progress.durationMs
    if not Analo_Type_isNumber(duration) then return -1
    if duration <= 0 then return -1
    position = progress.positionMs
    if not Analo_Type_isNumber(position) then return -1
    p = Int((position * 100.0#) / (duration * 1.0#))
    if p < 0 then p = 0
    if p > 100 then p = 100
    return p
end function

' Cards for the Continue Watching shelf.
'   progressList: all progress records of the active profile (the store's list; hidden/completed ones are filtered here)
'   catalogIndex: Analo_Home_indexCatalog(...) of the content the home can show
' Returns [ { item, progress, percent, resumeMs } ], most recent first, at most maxItems. Episodes of one series
' collapse into the most recent one (Android shows one card per series; the "next unwatched episode" rule needs the
' series detail and is not applied here).
function Analo_Home_continueCards(progressList as dynamic, profile as dynamic, policy as dynamic, catalogIndex as dynamic, maxItems as integer) as object
    cards = []
    if not Analo_Type_isArray(progressList) or not Analo_Type_isMap(catalogIndex) then return cards
    compiled = Analo_Authorization_compile(profile, policy)
    visible = []
    for each p in progressList
        if Analo_Progress_shouldShowInContinueWatching(p) and Analo_Type_isString(p.contentId) then
            if Analo_Authorization_canAccessCompiled(compiled, p.contentId) then visible.push(p)
        end if
    end for
    visible = Analo_Home_sortByLastPlayed(visible)
    seenSeries = CreateObject("roAssociativeArray")
    seenSeries.setModeCaseSensitive()
    limit = maxItems
    if limit > Analo_Home_maxShelfItems() then limit = Analo_Home_maxShelfItems()
    for each p in visible
        if cards.count() >= limit then exit for
        if catalogIndex.doesExist(p.contentId) then
            item = catalogIndex[p.contentId]
            collapse = false
            if Analo_Type_isString(item.seriesId) and item.seriesId <> "" then
                if seenSeries.doesExist(item.seriesId) then collapse = true else seenSeries[item.seriesId] = true
            end if
            if not collapse then
                decision = Analo_Progress_resumeDecision(p, item.durationMs)
                resumeMs = 0
                if decision.type = "Resume" then resumeMs = decision.positionMs
                cards.push({ item: item, progress: p, percent: Analo_Home_percent(p, item.durationMs), resumeMs: resumeMs })
            end if
        end if
    end for
    return cards
end function

' Stable insertion sort, lastPlayedAt descending (a missing timestamp counts as 0). Stable so equal timestamps keep
' the store's order. Input is not modified.
function Analo_Home_sortByLastPlayed(records as object) as object
    sorted = []
    for each r in records
        t = Analo_Home_stamp(r)
        slot = sorted.count()
        while slot > 0 and Analo_Home_stamp(sorted[slot - 1]) < t
            slot = slot - 1
        end while
        sorted.push(r)
        i = sorted.count() - 1
        while i > slot
            sorted[i] = sorted[i - 1]
            i = i - 1
        end while
        sorted[slot] = r
    end for
    return sorted
end function

function Analo_Home_stamp(record as dynamic) as double
    if Analo_Type_isMap(record) and Analo_Type_isNumber(record.lastPlayedAt) then return record.lastPlayedAt * 1.0#
    return 0.0#
end function

' The record with hidden = true: what "Remove from Continue watching" persists (it does not touch other profiles
' or the position). Returns invalid when the input is not a record.
function Analo_Home_hideRecord(progress as dynamic) as dynamic
    if not Analo_Type_isMap(progress) then return invalid
    copy = {}
    copy.append(progress)
    copy.hidden = true
    return copy
end function

' ---- Favorites ----------------------------------------------------------------------------------------------------

' Cards for the Favorites shelf: favorite ids (newest first) that the profile may see and that exist in the catalog.
' Live channels are included (the favorite ids hold channels and titles alike). Returns [ { item } ].
function Analo_Home_favoriteCards(favoriteIds as dynamic, profile as dynamic, policy as dynamic, catalogItems as dynamic, maxItems as integer) as object
    cards = []
    limit = maxItems
    if limit > Analo_Home_maxShelfItems() then limit = Analo_Home_maxShelfItems()
    for each item in Analo_Favorites_select(favoriteIds, profile, policy, catalogItems)
        if cards.count() >= limit then exit for
        cards.push({ item: item })
    end for
    return cards
end function

' ---- whole model --------------------------------------------------------------------------------------------------

' Everything the screen draws, from one input snapshot:
'   input = { profile, policy, progress: [records], favorites: [ids], catalog: [items], maxItems (optional) }
' Returns { start, entries: [ { id, textKey } ], shelves: [ { id, titleKey, cards, emptyKey } ] }. A shelf with no
' cards is kept so the screen shows its plain-text empty state instead of hiding the section.
function Analo_Home_buildModel(input as object) as object
    maxItems = Analo_Home_maxShelfItems()
    if Analo_Type_isNumber(input.maxItems) then maxItems = input.maxItems
    index = Analo_Home_indexCatalog(input.catalog)
    available = Analo_Home_available(input.profile, input.policy, input.catalog)
    return {
        start: Analo_Home_startDestination(input.profile, available)
        entries: Analo_Home_entries()
        shelves: [
            { id: "continue", titleKey: "movies_continue", cards: Analo_Home_continueCards(input.progress, input.profile, input.policy, index, maxItems), emptyKey: "home_continue_empty" }
            { id: "favorites", titleKey: "favorites_title", cards: Analo_Home_favoriteCards(input.favorites, input.profile, input.policy, input.catalog, maxItems), emptyKey: "home_favorites_empty" }
        ]
    }
end function

' Entry points under the top bar. Strings are Android's (nav_live_tv, menu_movies, menu_series).
function Analo_Home_entries() as object
    return [
        { id: "live", textKey: "nav_live_tv" }
        { id: "movies", textKey: "menu_movies" }
        { id: "series", textKey: "menu_series" }
    ]
end function

' Which sections have at least one item the profile may see. kind "live" feeds Live, "movie" Movies, "episode" and
' "series" Series.
function Analo_Home_available(profile as dynamic, policy as dynamic, catalogItems as dynamic) as object
    result = { live: false, movies: false, series: false }
    if not Analo_Type_isArray(catalogItems) then return result
    compiled = Analo_Authorization_compile(profile, policy)
    for each item in catalogItems
        if Analo_Type_isMap(item) and Analo_Authorization_canAccessCompiled(compiled, item.id) then
            if item.kind = "live" then
                result.live = true
            else if item.kind = "movie" then
                result.movies = true
            else if item.kind = "series" or item.kind = "episode" then
                result.series = true
            end if
        end if
    end for
    return result
end function

' ---- layout (pure, tested) ----------------------------------------------------------------------------------------

' Indexes of the cards whose image should be loaded when focusIndex is focused: the visible window plus one card of
' margin on each side. Everything else stays unloaded (low-end devices).
function Analo_Home_imageWindow(focusIndex as integer, visibleCount as integer, total as integer) as object
    first = focusIndex - visibleCount
    if first < 0 then first = 0
    last = focusIndex + visibleCount
    if last > total - 1 then last = total - 1
    return { first: first, last: last }
end function
