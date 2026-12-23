' Xtream flow specs through the fake HTTP port: per-category loading, concurrency, on-demand priority, the ingest filter,
' panels that ignore category_id, panels without categories, and error mapping.

function X_countUrls(http as Object, needle as String) as Integer
    n = 0
    for each r in http.requests
        if Instr(1, r.url, needle) > 0 then n = n + 1
    end for
    return n
end function

function X_cidRequests(http as Object, cid as String) as Integer
    n = 0
    for each r in http.requests
        if Fake_param(r.url, "category_id") = cid then n = n + 1
    end for
    return n
end function

function X_catNames(core as Object, section as String) as Object
    out = []
    for each c in core.categories(section)
        out.Push(c.name)
    end for
    return out
end function

sub SpecXtream(t as Object)
    t.begin("xtream")
    Fake_clean()
    GetGlobalAA().fakeSource = Fake_source()

    ' ---- the happy path, background loading of live ----
    http = Fake_http(Fake_panel(5, 4))
    core = Fake_core(http, { snapshotDir: "tmp:/analotest_" }, invalid)
    Fake_start(core)
    t.eq("loading", core.state, "state is loading right after load()")
    n = Fake_drain(core)
    t.ok(n < 1000, "the scheduler terminates")
    t.eq("ready", core.state, "state is ready after the load")
    t.eq(invalid, core.error, "no error")
    t.eq(1 + 5, http.requests.Count(), "one category list plus one request per category")
    t.eq(1, X_countUrls(http, "action=get_live_categories"), "the category list is requested once")
    t.eq(5, X_countUrls(http, "action=get_live_streams&category_id="), "streams are requested per category")
    t.eq(0, X_countUrls(http, "action=get_live_streams") - X_countUrls(http, "action=get_live_streams&category_id="), "no whole-catalog request")
    t.ok(core.stats.maxInFlightSeen <= 2, "never more than two requests in flight")
    t.eq(2, core.stats.maxInFlightSeen, "two requests are used in parallel")
    t.ok(http.maxPending <= 2, "the port never saw more than two pending transfers")
    cats = core.categories("live")
    t.eq(5, cats.Count(), "five categories")
    t.eq("Category 1", cats[0].name, "category names come from the list")
    t.eq(4, cats[0].itemCount, "category counts")
    t.ok(cats[0].loaded, "background load completed")
    items = core.items("live", "xt:2")
    t.eq(["xt:live:5", "xt:live:6", "xt:live:7", "xt:live:8"], Fake_ids(items), "items of a category")
    t.eq("Channel 5", items[0].name, "name")
    t.eq(5, items[0].number, "number")
    t.eq("epg5", items[0].epgId, "epg id")
    t.eq("https://img.example.test/5.png", items[0].logo, "logo")
    mem = core.memory()
    t.eq(20, mem.items, "memory report counts the items")
    t.eq(1, mem.copies, "the catalog is held once")
    t.ok(mem.approxBytes > 20 * 160, "memory estimate includes the per-item overhead")
    t.eq(0, mem.locators, "live URLs are not stored")
    t.ok(not core.isStale(), "fresh data is not stale")
    t.ok(Instr(1, FormatJson(core.progress()), "s3cr3t") = 0, "progress carries no secrets")

    ' ---- the ingest filter: hidden categories are never fetched or stored ----
    layout = CatalogLayout_setCategoryHidden(CatalogLayout_empty(), "live", "xt:2", true)
    http = Fake_http(Fake_panel(5, 4))
    core = Fake_core(http, invalid, layout)
    Fake_start(core)
    Fake_drain(core)
    t.eq(1 + 4, http.requests.Count(), "a hidden category is not requested")
    t.eq(0, X_cidRequests(http, "2"), "category 2 was never asked for")
    t.eq(16, core.memory().items, "records of hidden categories are not stored")
    t.eq(["Category 1", "Category 3", "Category 4", "Category 5"], X_catNames(core, "live"), "hidden category is not listed")
    t.eq("unknown", core.request("live", "xt:2"), "a hidden category cannot be requested")

    ' ---- on demand: nothing but the list until a category is requested ----
    http = Fake_http(Fake_panel(5, 4))
    core = Fake_core(http, { backgroundSections: [] }, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq(1, http.requests.Count(), "on-demand mode fetches only the category list")
    t.eq(5, core.categories("live").Count(), "categories are listed before their streams")
    t.eq(-1, core.categories("live")[0].itemCount, "an unloaded category has an unknown count")
    t.eq(0, core.items("live", "xt:3").Count(), "items are empty until loaded")
    t.eq("queued", core.request("live", "xt:3"), "request queues the category")
    t.eq("queued", core.request("live", "xt:3"), "a second request does not duplicate it")
    Fake_drain(core)
    t.eq(2, http.requests.Count(), "exactly one request for the category")
    t.eq(4, core.items("live", "xt:3").Count(), "the category is loaded")
    t.eq("loaded", core.request("live", "xt:3"), "a loaded category is not requested again")
    t.eq("unknown", core.request("live", "xt:nope"), "unknown category")
    t.eq("unknown", core.request("movies", "xt:vod:1"), "section that was never opened")

    ' ---- on-demand request jumps the background queue ----
    http = Fake_http(Fake_panel(8, 2))
    core = Fake_core(http, { maxInFlight: 1 }, invalid)
    Fake_start(core)
    while core.state <> "ready"
        core.pump(1)
    end while
    core.request("live", "xt:8")
    Fake_drain(core)
    order = []
    for each r in http.requests
        c = Fake_param(r.url, "category_id")
        if c <> "" then order.Push(c)
    end for
    t.eq(8, order.Count(), "all categories were fetched")
    where = -1
    for i = 0 to order.Count() - 1
        if order[i] = "8" then where = i
    end for
    t.ok(where >= 0 and where <= 1, "the requested category is fetched ahead of the background queue (position " + S(where) + ")")

    ' ---- a panel that ignores category_id (answers with everything) ----
    http = Fake_http(Fake_panel(6, 5))
    http.ignoreCategory = true
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("ready", core.state, "ignored category_id: ready")
    t.ok(http.requests.Count() <= 1 + 2, "ignored category_id: queued per-category requests are dropped (" + S(http.requests.Count()) + " requests)")
    t.eq(30, core.memory().items, "ignored category_id: every item exactly once, no duplicates")
    t.eq(6, core.categories("live").Count(), "ignored category_id: every category is complete")
    t.eq(5, core.items("live", "xt:4").Count(), "ignored category_id: items land in their own category")

    ' ---- a panel with no categories: the whole list is loaded once ----
    http = Fake_http(Fake_panel(3, 2))
    http.forceBody["get_live_categories"] = "[]"
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("ready", core.state, "no categories: ready")
    t.eq(2, http.requests.Count(), "no categories: the list plus one whole request")
    t.eq(6, core.memory().items, "no categories: items are loaded")
    t.eq(3, core.categories("live").Count(), "no categories: categories are rebuilt from the items")

    ' ---- a category with no streams is not listed ----
    panel = Fake_panel(3, 2)
    panel.streams["2"] = []
    http = Fake_http(panel)
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq(["Category 1", "Category 3"], X_catNames(core, "live"), "an empty category is dropped from the list (Android)")

    ' ---- movies and series on demand, locators for movies ----
    http = Fake_http(Fake_panel(2, 2))
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("loading", core.ensureSection("movies"), "movies list is requested on demand")
    Fake_drain(core)
    t.eq("ready", core.ensureSection("movies"), "movies list is ready")
    t.eq(1, core.categories("movies").Count(), "movies categories")
    core.request("movies", "xt:vod:7")
    Fake_drain(core)
    movies = core.items("movies", "xt:vod:7")
    t.eq("Film One", movies[0].title, "movie title")
    t.eq(3600000, movies[0].durationMs, "movie duration")
    t.eq(1999, movies[0].year, "movie year")
    t.eq("http://panel.example.test:8080/movie/demo-user/s3cr3t-pass/9001.mkv", core.resolveUrl("xt:vod:9001"), "movie locator uses the container extension")
    t.eq(1, core.memory().locators, "only the movie has a stored locator")
end sub

sub SpecXtreamErrors(t as Object)
    t.begin("xtream-errors")
    Fake_clean()
    GetGlobalAA().fakeSource = Fake_source()
    secret = "s3cr3t-pass"

    cases = [
        { name: "401", status: 401, body: "", code: "unauthorized", key: "error_unauthorized" },
        { name: "403", status: 403, body: "", code: "forbidden", key: "error_unauthorized" },
        { name: "object answer (rejected credentials)", status: 200, body: "{" + Chr(34) + "user_info" + Chr(34) + ":{}}", code: "unauthorized", key: "error_unauthorized" },
        { name: "empty body", status: 200, body: "", code: "unauthorized", key: "error_unauthorized" },
        { name: "garbage body", status: 200, body: "<html>nope</html>", code: "malformed", key: "error_malformed" },
        { name: "404", status: 404, body: "", code: "notFound", key: "error_network" },
        { name: "timeout", status: -28, body: "", code: "timeout", key: "error_network" },
        { name: "connection refused", status: -7, body: "", code: "network", key: "error_network" },
        { name: "tls failure", status: -60, body: "", code: "tls", key: "error_network" },
        { name: "server error", status: 500, body: "", code: "server", key: "error_network" }
    ]
    for each c in cases
        http = Fake_http(Fake_panel(2, 2))
        if c.status <> 200 then http.forceStatus["get_live_categories"] = c.status
        if c.status = 200 then http.forceBody["get_live_categories"] = c.body
        core = Fake_core(http, { retries: 0 }, invalid)
        Fake_start(core)
        Fake_drain(core)
        t.eq("error", core.state, c.name + ": state is error")
        if core.error <> invalid then
            t.eq(c.code, core.error.code, c.name + ": code")
            t.eq(c.key, core.error.localeKey, c.name + ": locale key")
            t.ok(Instr(1, FormatJson(core.error), secret) = 0 and Instr(1, FormatJson(core.error), "demo-user") = 0, c.name + ": the error holds no credentials")
        else
            t.ok(false, c.name + ": error object missing")
        end if
    end for

    ' transient failures are retried once, then reported
    http = Fake_http(Fake_panel(2, 2))
    Fake_failFirst(http, "get_live_categories", "", 503, 1)
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("ready", core.state, "one transient failure is retried and recovers")
    t.eq(1, core.stats.retries, "retry counted")
    http = Fake_http(Fake_panel(2, 2))
    Fake_failFirst(http, "get_live_categories", "", 503, 5)
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("error", core.state, "a persistent failure is reported")
    t.eq(2, http.requests.Count(), "one try plus one retry, no more")
    http = Fake_http(Fake_panel(2, 2))
    Fake_failFirst(http, "get_live_categories", "", 401, 5)
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq(1, http.requests.Count(), "401 is not retried")

    ' one category failing does not fail the catalog
    http = Fake_http(Fake_panel(4, 2))
    http.forceStatus["get_live_streams|3"] = -28
    core = Fake_core(http, { retries: 0 }, invalid)
    Fake_start(core)
    Fake_drain(core)
    t.eq("ready", core.state, "a failed category does not fail the load")
    cats = core.categories("live")
    failed = 0
    okCount = 0
    for each c in cats
        if c.failed then failed = failed + 1
        if c.loaded then okCount = okCount + 1
    end for
    t.eq(1, failed, "exactly one category is marked failed")
    t.eq(3, okCount, "the others loaded")
    t.eq("error_network", cats[2].errorKey, "the failed category carries a locale key")
    http.forceStatus.Delete("get_live_streams|3")
    core.request("live", "xt:3")
    Fake_drain(core)
    t.eq(2, core.items("live", "xt:3").Count(), "a failed category can be retried by requesting it again")

    ' movies failing never fails live
    http = Fake_http(Fake_panel(2, 2))
    http.forceStatus["get_vod_categories"] = 500
    core = Fake_core(http, { retries: 0 }, invalid)
    Fake_start(core)
    Fake_drain(core)
    core.ensureSection("movies")
    Fake_drain(core)
    t.eq("ready", core.state, "a movies failure does not fail the live catalog")
    t.eq(2, core.categories("live").Count(), "live is intact")

    ' invalid source
    GetGlobalAA().fakeSource = invalid
    core = Fake_core(Fake_http(invalid), invalid, invalid)
    Fake_start(core)
    t.eq("error", core.state, "no saved source is an error")
    t.eq("invalidConfig", core.error.code, "no saved source is invalidConfig")
    t.eq("error_invalid_config", core.error.localeKey, "invalidConfig locale key")
    GetGlobalAA().fakeSource = { type: "xtream", server: "ftp://x", username: "u", password: "p" }
    Fake_start(core)
    t.eq("invalidConfig", core.error.code, "a non-http server is invalidConfig")
    GetGlobalAA().fakeSource = { type: "xtream", server: "http://x.example.test", username: "", password: "p" }
    Fake_start(core)
    t.eq("invalidConfig", core.error.code, "an empty user name is invalidConfig")
    GetGlobalAA().fakeSource = Fake_source()
end sub
