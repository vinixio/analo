' Home logic specs. Cases are derived from Android (core/domain ContinueWatching.list, ProgressRules, Favorites,
' AnalogViewModel.startDestination) and from shared/fixtures/progress.json (mounted as ext1:).

function HomeTest_item(id as String, kind as String, title as String) as Object
    return { id: id, kind: kind, title: title, posterUrl: "http://img/" + title, durationMs: 600000 }
end function

function HomeTest_rec(id as String, pos as Integer, maxPos as Integer, status as String, hidden as Boolean, played as LongInteger) as Object
    return { contentId: id, positionMs: pos, maxPositionMs: maxPos, durationMs: 600000, status: status, hidden: hidden, lastPlayedAt: played }
end function

function HomeTest_ids(cards as Object) as Object
    ids = []
    for each c in cards
        ids.push(c.item.id)
    end for
    return ids
end function

function HomeTest_catalog() as Object
    return [
        HomeTest_item("xt:vod:1", "movie", "One")
        HomeTest_item("xt:vod:2", "movie", "Two")
        HomeTest_item("xt:vod:3", "movie", "Three")
        { id: "xt:episode:11", kind: "episode", title: "S1E1", seriesId: "xt:series:9", durationMs: 600000 }
        { id: "xt:episode:12", kind: "episode", title: "S1E2", seriesId: "xt:series:9", durationMs: 600000 }
        HomeTest_item("xt:live:5", "live", "News")
    ]
end function

sub SpecContinueFixtures(t as Object)
    t.begin("fixture")
    text = ReadAsciiFile("ext1:/progress.json")
    t.ok(text <> invalid and text <> "", "progress.json is mounted")
    fixture = ParseJson(text)
    cases = fixture.continueWatching
    t.ok(cases.count() > 0, "fixture has Continue Watching cases")
    admin = { role: "Administrator" }
    for each c in cases
        rec = c.progress
        rec.contentId = "xt:vod:1"
        rec.lastPlayedAt = 1000
        index = Analo_Home_indexCatalog([HomeTest_item("xt:vod:1", "movie", "One")])
        cards = Analo_Home_continueCards([rec], admin, { allowed: [], denied: [] }, index, 20)
        t.eq(c.expect, cards.count() = 1, "shelf shows the record: " + c.name)
    end for
end sub

sub SpecContinue(t as Object)
    t.begin("continue")
    admin = { role: "Administrator" }
    open = { allowed: [], denied: [] }
    index = Analo_Home_indexCatalog(HomeTest_catalog())
    list = [
        HomeTest_rec("xt:vod:1", 100000, 100000, "InProgress", false, 100)
        HomeTest_rec("xt:vod:2", 200000, 200000, "InProgress", false, 300)
        HomeTest_rec("xt:vod:3", 300000, 300000, "InProgress", false, 200)
    ]
    t.eq(["xt:vod:2", "xt:vod:3", "xt:vod:1"], HomeTest_ids(Analo_Home_continueCards(list, admin, open, index, 20)), "ordered by lastPlayedAt descending")
    t.eq("xt:vod:1", list[0].contentId, "input list is not reordered")

    tie = [HomeTest_rec("xt:vod:1", 100000, 100000, "InProgress", false, 50), HomeTest_rec("xt:vod:2", 100000, 100000, "InProgress", false, 50)]
    t.eq(["xt:vod:1", "xt:vod:2"], HomeTest_ids(Analo_Home_continueCards(tie, admin, open, index, 20)), "equal timestamps keep store order")

    list[1].hidden = true
    t.eq(["xt:vod:3", "xt:vod:1"], HomeTest_ids(Analo_Home_continueCards(list, admin, open, index, 20)), "hidden record is dropped")
    list[1].hidden = false
    list[2].maxPositionMs = 14999
    t.eq(["xt:vod:2", "xt:vod:1"], HomeTest_ids(Analo_Home_continueCards(list, admin, open, index, 20)), "under 15 s at the furthest point is dropped")
    list[2].maxPositionMs = 300000
    list[0].status = "Completed"
    t.eq(["xt:vod:2", "xt:vod:3"], HomeTest_ids(Analo_Home_continueCards(list, admin, open, index, 20)), "completed record is dropped")
    list[0].status = "InProgress"

    child = { role: "Child" }
    t.eq([], HomeTest_ids(Analo_Home_continueCards(list, child, open, index, 20)), "restricted profile without allows sees nothing")
    t.eq(["xt:vod:3"], HomeTest_ids(Analo_Home_continueCards(list, child, { allowed: ["xt:vod:3"], denied: [] }, index, 20)), "restricted profile sees only allowed ids")
    t.eq(["xt:vod:2", "xt:vod:1"], HomeTest_ids(Analo_Home_continueCards(list, admin, { allowed: [], denied: ["xt:vod:3"] }, index, 20)), "deny wins for an administrator")

    t.eq(2, Analo_Home_continueCards(list, admin, open, index, 2).count(), "maxItems limits the shelf")
    many = []
    for i = 1 to 40
        many.push(HomeTest_rec("xt:vod:1", 100000, 100000, "InProgress", false, i))
    end for
    t.eq(Analo_Home_maxShelfItems(), Analo_Home_continueCards(many, admin, open, index, 500).count(), "shelf never exceeds the render cap")

    unknown = [HomeTest_rec("xt:vod:99", 100000, 100000, "InProgress", false, 1)]
    t.eq(0, Analo_Home_continueCards(unknown, admin, open, index, 20).count(), "record whose content is not in the catalog is dropped (Android mapNotNull)")

    eps = [HomeTest_rec("xt:episode:11", 100000, 100000, "InProgress", false, 10), HomeTest_rec("xt:episode:12", 100000, 100000, "InProgress", false, 20)]
    cards = Analo_Home_continueCards(eps, admin, open, index, 20)
    t.eq(["xt:episode:12"], HomeTest_ids(cards), "one card per series, the most recent episode")

    cards = Analo_Home_continueCards([HomeTest_rec("xt:vod:1", 150000, 150000, "InProgress", false, 1)], admin, open, index, 20)
    t.eq(25, cards[0].percent, "percent is position over duration")
    t.eq(150000, cards[0].resumeMs, "resume position comes from the resume rule")
    near = Analo_Home_continueCards([HomeTest_rec("xt:vod:1", 1000, 300000, "InProgress", false, 1)], admin, open, index, 20)
    t.eq(0, near[0].resumeMs, "rewound under 15 s restarts (resume rule)")

    noDuration = HomeTest_rec("xt:vod:1", 150000, 150000, "InProgress", false, 1)
    noDuration.durationMs = invalid
    index2 = Analo_Home_indexCatalog([{ id: "xt:vod:1", kind: "movie", title: "One" }])
    t.eq(-1, Analo_Home_continueCards([noDuration], admin, open, index2, 20)[0].percent, "unknown duration draws no bar")
    t.eq(100, Analo_Home_percent({ positionMs: 700000 }, 600000), "percent is clamped to 100")

    hidden = Analo_Home_hideRecord(list[0])
    t.eq(true, hidden.hidden, "removing sets hidden")
    t.eq(false, list[0].hidden, "removing does not modify the input")
    t.eq(list[0].positionMs, hidden.positionMs, "removing keeps the position")
    t.eq(invalid, Analo_Home_hideRecord(invalid), "hideRecord of nothing is nothing")
    t.eq(0, Analo_Home_continueCards(invalid, admin, open, index, 20).count(), "no progress list is an empty shelf")
end sub

sub SpecFavorites(t as Object)
    t.begin("favorites")
    admin = { role: "Administrator" }
    open = { allowed: [], denied: [] }
    catalog = HomeTest_catalog()
    cards = Analo_Home_favoriteCards(["xt:live:5", "xt:vod:2", "xt:vod:404", "xt:vod:1"], admin, open, catalog, 20)
    t.eq(["xt:live:5", "xt:vod:2", "xt:vod:1"], HomeTest_ids(cards), "favorites keep newest-first order and drop unknown ids")
    cards = Analo_Home_favoriteCards(["xt:live:5", "xt:vod:2"], { role: "Child" }, { allowed: ["xt:vod:2"], denied: [] }, catalog, 20)
    t.eq(["xt:vod:2"], HomeTest_ids(cards), "favorites never grant access")
    t.eq(0, Analo_Home_favoriteCards([], admin, open, catalog, 20).count(), "no favorites is an empty shelf")
    t.eq(1, Analo_Home_favoriteCards(["xt:live:5", "xt:vod:2"], admin, open, catalog, 1).count(), "favorites respect maxItems")
    t.eq(0, Analo_Home_favoriteCards(invalid, admin, open, catalog, 20).count(), "invalid favorites is an empty shelf")
end sub

sub SpecStart(t as Object)
    t.begin("start")
    t.eq("live", Analo_Home_startDestination({ startScreen: "Live" }, invalid), "Live opens live")
    t.eq("movies", Analo_Home_startDestination({ startScreen: "Movies" }, invalid), "Movies opens movies")
    t.eq("series", Analo_Home_startDestination({ startScreen: "Series" }, invalid), "Series opens series")
    t.eq("movies", Analo_Home_startDestination({ startScreen: "M" }, invalid), "store letter M is read")
    t.eq("series", Analo_Home_startDestination({ startScreen: "S" }, invalid), "store letter S is read")
    t.eq("live", Analo_Home_startDestination({ startScreen: "Nope" }, invalid), "unknown value falls back to Live (Android default)")
    t.eq("live", Analo_Home_startDestination({}, invalid), "missing start screen falls back to Live")
    t.eq("live", Analo_Home_startDestination(invalid, invalid), "no profile falls back to Live")

    all = { live: true, movies: true, series: true }
    t.eq("movies", Analo_Home_startDestination({ startScreen: "Movies" }, all), "available preferred section is kept")
    t.eq("live", Analo_Home_startDestination({ startScreen: "Movies" }, { live: true, movies: false, series: true }), "empty preferred section falls through to Live first")
    t.eq("series", Analo_Home_startDestination({ startScreen: "Movies" }, { live: false, movies: false, series: true }), "then to the first section with content")
    t.eq("movies", Analo_Home_startDestination({ startScreen: "Movies" }, { live: false, movies: false, series: false }), "nothing available keeps the preference (section shows its empty state)")

    t.eq("profiles", Analo_Home_route({ role: "Administrator", startScreen: "Movies" }, invalid, true), "start-up gate: Administrator opens the profile picker")
    t.eq("movies", Analo_Home_route({ role: "Administrator", startScreen: "Movies" }, invalid, false), "after picking a profile the start screen is used")
    for each role in ["Standard", "Child", "Guest"]
        t.eq("series", Analo_Home_route({ role: role, startScreen: "Series" }, invalid, true), role + " opens its start screen at start-up")
    end for
end sub

sub SpecModel(t as Object)
    t.begin("model")
    admin = { id: "p1", role: "Administrator", startScreen: "Live" }
    model = Analo_Home_buildModel({ profile: admin, policy: { allowed: [], denied: [] }, progress: [], favorites: [], catalog: HomeTest_catalog() })
    t.eq(2, model.shelves.count(), "two shelves")
    t.eq("continue", model.shelves[0].id, "Continue watching comes first")
    t.eq("favorites", model.shelves[1].id, "Favorites comes second")
    t.eq(0, model.shelves[0].cards.count(), "empty Continue watching has no cards")
    t.eq("home_continue_empty", model.shelves[0].emptyKey, "empty Continue watching has plain text")
    t.eq("home_favorites_empty", model.shelves[1].emptyKey, "empty Favorites has plain text")
    t.eq(["live", "movies", "series"], [model.entries[0].id, model.entries[1].id, model.entries[2].id], "entries are Live, Movies, Series")
    t.eq("nav_live_tv", model.entries[0].textKey, "entries use Android string keys")

    only = Analo_Home_available(admin, { allowed: [], denied: [] }, [HomeTest_item("xt:vod:1", "movie", "One")])
    t.eq(false, only.live, "no live content")
    t.eq(true, only.movies, "movie content")
    modelM = Analo_Home_buildModel({ profile: admin, policy: { allowed: [], denied: [] }, progress: [], favorites: [], catalog: [HomeTest_item("xt:vod:1", "movie", "One")] })
    t.eq("movies", modelM.start, "model start falls back to a section with content")
    child = Analo_Home_available({ role: "Child" }, { allowed: [], denied: [] }, HomeTest_catalog())
    t.eq(false, child.movies, "restricted profile without allows has nothing available")
end sub

sub SpecWindow(t as Object)
    t.begin("window")
    w = Analo_Home_imageWindow(0, 8, 20)
    t.eq([0, 8], [w.first, w.last], "window at the start covers the first screenful plus margin")
    w = Analo_Home_imageWindow(10, 8, 20)
    t.eq([2, 18], [w.first, w.last], "window in the middle covers both directions")
    w = Analo_Home_imageWindow(19, 8, 20)
    t.eq([11, 19], [w.first, w.last], "window at the end is clamped")
    w = Analo_Home_imageWindow(0, 8, 3)
    t.eq([0, 2], [w.first, w.last], "window is clamped to a short shelf")
end sub
