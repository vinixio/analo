' Snapshot cache, M3U, URL resolution and runtime layout changes.

sub SpecSnapshotCache(t as Object)
    t.begin("cache")
    Fake_clean()
    GetGlobalAA().fakeSource = Fake_source()
    GetGlobalAA().fakeNow = 1700000000
    fs = CreateObject("roFileSystem")

    http = Fake_http(Fake_panel(4, 3))
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.ok(fs.Exists("tmp:/analotest_analo_catalog_live.snap"), "the live snapshot is written when the load goes idle")
    text = ReadAsciiFile("tmp:/analotest_analo_catalog_live.snap")
    t.ok(Instr(1, text, "s3cr3t") = 0 and Instr(1, text, "demo-user") = 0 and Instr(1, text, "panel.example.test") = 0, "the snapshot holds no credentials, host or URLs")

    ' a fresh snapshot: no network at all
    GetGlobalAA().fakeNow = 1700000000 + 3600
    http2 = Fake_http(Fake_panel(4, 3))
    core2 = Fake_core(http2, { keepCache: true }, invalid)
    Fake_start(core2)
    t.eq("ready", core2.state, "a fresh snapshot is ready immediately")
    Fake_drain(core2)
    t.eq(0, http2.requests.Count(), "a fresh snapshot needs no request")
    t.ok(not core2.isStale(), "a fresh snapshot is not stale")
    t.eq(12, core2.memory().items, "snapshot items restored")
    t.eq(Fake_ids(core.items("live", "xt:2")), Fake_ids(core2.items("live", "xt:2")), "snapshot items match the originals")
    t.eq("Channel 4", core2.items("live", "xt:2")[0].name, "snapshot field values")

    ' an expired snapshot is served stale and refreshed in the background
    GetGlobalAA().fakeNow = 1700000000 + 7 * 3600
    panel3 = Fake_panel(4, 3)
    panel3.streams["1"][0].name = "Renamed Channel"
    http3 = Fake_http(panel3)
    core3 = Fake_core(http3, { keepCache: true }, invalid)
    Fake_start(core3)
    t.eq("ready", core3.state, "an expired snapshot is served right away")
    t.ok(core3.isStale(), "an expired snapshot is flagged stale")
    t.eq("Channel 1", core3.items("live", "xt:1")[0].name, "stale data is visible before the refresh")
    Fake_drain(core3)
    t.ok(not core3.isStale(), "the refresh clears the stale flag")
    t.eq("Renamed Channel", core3.items("live", "xt:1")[0].name, "refreshed data replaces the stale data")
    t.eq(1 + 4, http3.requests.Count(), "refresh re-fetches the list and the categories")
    t.eq(12, core3.memory().items, "refresh does not duplicate items")

    ' a stale snapshot with refreshStale off is served as it is (the snapshot was rewritten at +7 h, so +14 h is expired again)
    GetGlobalAA().fakeNow = 1700000000 + 14 * 3600
    http4 = Fake_http(Fake_panel(4, 3))
    core4 = Fake_core(http4, { refreshStale: false, keepCache: true }, invalid)
    Fake_start(core4)
    Fake_drain(core4)
    t.eq(0, http4.requests.Count(), "refreshStale off: no request")
    t.ok(core4.isStale(), "refreshStale off: stays stale")

    ' a failed refresh keeps the stale data
    http5 = Fake_http(Fake_panel(4, 3))
    http5.forceStatus["get_live_categories"] = -7
    core5 = Fake_core(http5, { retries: 0, keepCache: true }, invalid)
    Fake_start(core5)
    Fake_drain(core5)
    t.eq("ready", core5.state, "a failed refresh keeps the catalog ready")
    t.eq(12, core5.memory().items, "a failed refresh keeps the data")
    t.ok(core5.isStale(), "a failed refresh stays stale")

    ' another account must not see this snapshot
    other = Fake_source()
    other.username = "someone-else"
    GetGlobalAA().fakeSource = other
    GetGlobalAA().fakeNow = 1700000000 + 3600
    http6 = Fake_http(Fake_panel(4, 3))
    core6 = Fake_core(http6, { keepCache: true }, invalid)
    Fake_start(core6)
    t.eq("loading", core6.state, "a snapshot of another account is ignored")
    Fake_drain(core6)
    t.ok(http6.requests.Count() > 0, "the other account loads from the network")
    GetGlobalAA().fakeSource = Fake_source()

    ' a layout that now hides a category drops its restored items; unhiding fetches it
    Fake_clean()
    GetGlobalAA().fakeNow = 1700000000
    http7 = Fake_http(Fake_panel(4, 3))
    core7 = Fake_core(http7, invalid, invalid)
    Fake_start(core7)
    Fake_drain(core7)
    hide = CatalogLayout_setCategoryHidden(CatalogLayout_empty(), "live", "xt:2", true)
    http8 = Fake_http(Fake_panel(4, 3))
    core8 = Fake_core(http8, { keepCache: true }, hide)
    Fake_start(core8)
    Fake_drain(core8)
    t.eq(9, core8.memory().items, "restored items of a now-hidden category are dropped")
    t.eq(0, http8.requests.Count(), "nothing needs fetching")
    core8.setLayout(CatalogLayout_empty())
    Fake_drain(core8)
    t.eq(12, core8.memory().items, "unhiding a category fetches it")
    t.eq(1, http8.requests.Count(), "only the unhidden category was fetched")

    ' corrupt snapshot falls back to the network
    WriteAsciiFile("tmp:/analotest_analo_catalog_live.snap", "garbage")
    http9 = Fake_http(Fake_panel(2, 2))
    core9 = Fake_core(http9, { keepCache: true }, invalid)
    Fake_start(core9)
    Fake_drain(core9)
    t.eq("ready", core9.state, "a corrupt snapshot falls back to the network")
    t.eq(4, core9.memory().items, "and the data loads")
    Fake_clean()
end sub

sub SpecM3u(t as Object)
    t.begin("m3u")
    Fake_clean()
    GetGlobalAA().fakeSource = { type: "m3u", url: "http://lists.example.test/me/list.m3u?token=SECRET-TOKEN" }
    GetGlobalAA().fakeNow = 1700000000
    fs = CreateObject("roFileSystem")
    http = Fake_http(invalid)
    http.playlist = Fake_m3u(4, 25)
    core = Fake_core(http, { chunkBytes: 4096 }, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("ready", core.state, "m3u: ready")
    t.eq(1, http.requests.Count(), "m3u: one download")
    t.ok(http.requests[0].toFile <> invalid and Left(http.requests[0].toFile, 5) = "tmp:/", "m3u: downloaded to a file in tmp:/, not memory")
    t.ok(not fs.Exists(http.requests[0].toFile), "m3u: the downloaded file is deleted after parsing")
    t.eq(100, core.memory().items, "m3u: all channels parsed in chunks")
    t.eq(4, core.categories("live").Count(), "m3u: groups become categories")
    first = core.items("live", core.categories("live")[0].id)
    t.eq("Channel 1", first[0].name, "m3u: channel name")
    t.eq(1, first[0].number, "m3u: tvg-chno")
    t.eq(100, core.memory().locators, "m3u: one locator per channel")
    t.eq("https://stream.example.test/u/p/1.m3u8", core.resolveUrl(first[0].id), "m3u: the first channel resolves through the locator map")
    t.ok(not fs.Exists("tmp:/analotest_analo_catalog_live.snap"), "m3u: no snapshot is written (the playlist URLs are secrets)")
    t.eq("loaded", core.request("live", core.categories("live")[0].id), "m3u: categories are always loaded")

    ' ingest filter drops a group before storing
    groupId = core.categories("live")[1].id
    layout = CatalogLayout_setCategoryHidden(CatalogLayout_empty(), "live", groupId, true)
    http = Fake_http(invalid)
    http.playlist = Fake_m3u(4, 25)
    core = Fake_core(http, invalid, layout)
    Fake_start(core)
    Fake_drain(core)
    t.eq(75, core.memory().items, "m3u: hidden group dropped at ingest")
    t.eq(75, core.memory().locators, "m3u: no locators for hidden channels")
    t.eq(3, core.categories("live").Count(), "m3u: hidden group not listed")

    ' errors
    http = Fake_http(invalid)
    http.playlist = "<html>not a playlist</html>"
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("error", core.state, "m3u: a page that is not a playlist is an error")
    t.eq("empty", core.error.code, "m3u: Empty like Android")
    t.eq("error_empty", core.error.localeKey, "m3u: Empty locale key")
    http = Fake_http(invalid)
    http.respond = function(req as Object) as Object
        return { status: 404, body: "" }
    end function
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("notFound", core.error.code, "m3u: 404 is notFound")
    t.ok(Instr(1, FormatJson(core.error), "SECRET-TOKEN") = 0, "m3u: the error holds no URL or token")
    t.ok(not fs.Exists("tmp:/analo_playlist.tmp"), "m3u: no download file left after a failure")

    ' 13,000-channel playlist
    clock = CreateObject("roTimespan")
    http = Fake_http(invalid)
    http.playlist = Fake_m3u(130, 100)
    core = Fake_core(http, { chunkBytes: 65536 }, invalid)
    Fake_start(core)
    clock.Mark()
    Fake_drain(core)
    ms = clock.TotalMilliseconds()
    t.eq(13000, core.memory().items, "m3u 13,000: all channels")
    t.eq(130, core.categories("live").Count(), "m3u 13,000: all groups")
    mem = core.memory()
    t.info("scale m3u: 13000 channels parsed in " + S(ms) + " ms on the host interpreter (not a Roku), estimated memory " + S(mem.approxBytes) + " bytes including " + S(mem.locators) + " locators (ESTIMATE)")
    GetGlobalAA().fakeSource = Fake_source()
end sub

sub SpecResolve(t as Object)
    t.begin("resolve")
    Fake_clean()
    GetGlobalAA().fakeNow = 1700000000
    src = Fake_source()
    src.password = "p w+d/é"
    src.password = "p w+d/x"
    GetGlobalAA().fakeSource = src
    http = Fake_http(Fake_panel(3, 3))
    core = Fake_core(http, { backgroundSections: [] }, invalid)
    Fake_start(core)
    Fake_drain(core)
    ' live is not loaded yet: an unknown id is allowed (the caller's authorization decides)
    t.eq("http://panel.example.test:8080/live/demo-user/p%20w%2Bd%2Fx/5.m3u8", core.resolveUrl("xt:live:5"), "live pattern: trailing slash trimmed, credentials percent-encoded like Android")
    t.eq(invalid, core.resolveUrl("xt:vod:1"), "an unknown movie has no locator")
    t.eq(invalid, core.resolveUrl("m3u:abc"), "an m3u id has no locator on an Xtream source")
    t.eq(invalid, core.resolveUrl("xt:live:"), "an empty stream id is refused")
    core.registerLocator("xt:episode:77", "http://panel.example.test:8080/series/u/p/77.mkv")
    t.eq("http://panel.example.test:8080/series/u/p/77.mkv", core.resolveUrl("xt:episode:77"), "a registered locator resolves")

    ' once everything is loaded an unknown id is refused, and hidden ids are always refused
    layout = CatalogLayout_setItemsHidden(CatalogLayout_empty(), "live", ["xt:live:2"], true)
    http = Fake_http(Fake_panel(3, 3))
    core = Fake_core(http, invalid, layout)
    Fake_start(core)
    Fake_drain(core)
    t.ok(core.resolveUrl("xt:live:9") <> invalid, "a loaded channel resolves")
    t.eq(invalid, core.resolveUrl("xt:live:2"), "a channel hidden by the household is refused")
    t.eq(invalid, core.resolveUrl("xt:live:99"), "an id that is not in the loaded catalog is refused")
    hideCat = CatalogLayout_setCategoryHidden(CatalogLayout_empty(), "live", "xt:1", true)
    http = Fake_http(Fake_panel(3, 3))
    core = Fake_core(http, invalid, hideCat)
    Fake_start(core)
    Fake_drain(core)
    t.eq(invalid, core.resolveUrl("xt:live:1"), "a channel in a hidden category is refused (Android registers no locator for it)")
    GetGlobalAA().fakeSource = Fake_source()
end sub

sub SpecRuntimeLayout(t as Object)
    t.begin("runtime-layout")
    Fake_clean()
    GetGlobalAA().fakeNow = 1700000000
    GetGlobalAA().fakeSource = Fake_source()
    http = Fake_http(Fake_panel(4, 3))
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    before = core.memory().approxBytes
    hide = CatalogLayout_setCategoryHidden(CatalogLayout_empty(), "live", "xt:3", true)
    core.setLayout(hide)
    t.eq(9, core.memory().items, "hiding a category releases its items")
    t.ok(core.memory().approxBytes < before, "memory estimate shrinks")
    t.eq(3, core.categories("live").Count(), "the hidden category is no longer listed")
    t.eq(0, core.items("live", "xt:3").Count(), "its items are not served")
    nl = CatalogLayout_empty()
    nl.numbers["xt:live:1"] = 500
    nl = CatalogLayout_withItemOrder(nl, "live", "xt:1", ["xt:live:3"])
    core.setLayout(nl)
    Fake_drain(core)
    t.eq(12, core.memory().items, "showing it again loads it again")
    items = core.items("live", "xt:1")
    t.eq(["xt:live:3", "xt:live:1", "xt:live:2"], Fake_ids(items), "item order applies at read time")
    t.eq(500, items[1].number, "number override applies at read time")
    t.eq(1, core.view("live")[0].items[0].number - 2, "the stored record keeps its source number (the override is not written back)")
    Fake_clean()
end sub
