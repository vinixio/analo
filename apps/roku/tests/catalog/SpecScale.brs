' The 13,000-channel synthetic case: 130 categories of 100 channels. Measures logic and counts on the host interpreter;
' the timings are interpreter timings and say nothing about a Roku. Memory numbers are the core's own estimate.

sub SpecScale(t as Object)
    t.begin("scale")
    Fake_clean()
    GetGlobalAA().fakeSource = Fake_source()
    clock = CreateObject("roTimespan")

    http = Fake_http(Fake_panel(130, 100))
    core = Fake_core(http, invalid, invalid)
    Fake_start(core)
    clock.Mark()
    n = Fake_drain(core)
    ms = clock.TotalMilliseconds()
    t.eq("ready", core.state, "13,000 channels: ready")
    t.eq(131, http.requests.Count(), "13,000 channels: 1 list + 130 category requests")
    t.eq(2, core.stats.maxInFlightSeen, "13,000 channels: concurrency stayed at 2")
    t.ok(http.maxPending <= 2, "13,000 channels: never more than two transfers pending")
    mem = core.memory()
    t.eq(13000, mem.items, "13,000 channels: all stored")
    t.eq(130, mem.categories, "13,000 channels: 130 categories")
    t.eq(1, mem.copies, "13,000 channels: one copy")
    t.info("scale: 13000 channels loaded in " + S(ms) + " ms on the host interpreter (not a Roku), estimated catalog memory " + S(mem.approxBytes) + " bytes (" + S(Int(mem.approxBytes / 13000)) + " per channel, ESTIMATE)")
    view = core.view("live")
    total = 0
    for each c in view
        total = total + c.items.Count()
    end for
    t.eq(13000, total, "13,000 channels: the layout view lists all of them")
    probe = core.items("live", "xt:1")
    probe[0].probe = "shared"
    t.eq("shared", view[0].items[0].probe, "13,000 channels: view and per-category read share the same records (no second copy)")
    t.ok(core.resolveUrl("xt:live:13000") <> invalid, "13,000 channels: the last channel resolves")
    t.eq(invalid, core.resolveUrl("xt:live:13001"), "13,000 channels: an id that does not exist is refused once everything is loaded")

    ' layout while ingesting: 10 hidden categories are never fetched; numbers, hidden items and order apply
    layout = CatalogLayout_empty()
    for i = 1 to 10
        layout = CatalogLayout_setCategoryHidden(layout, "live", "xt:" + S(i * 13), true)
    end for
    layout = CatalogLayout_setItemsHidden(layout, "live", ["xt:live:1", "xt:live:2"], true)
    layout = CatalogLayout_withCategoryOrder(layout, "live", ["xt:128", "xt:127"])
    layout.numbers["xt:live:3"] = 9000
    http = Fake_http(Fake_panel(130, 10))
    core = Fake_core(http, invalid, layout)
    Fake_start(core)
    clock.Mark()
    Fake_drain(core)
    t.eq(121, http.requests.Count(), "layout: hidden categories are not requested (1 list + 120)")
    t.eq(1200, core.memory().items, "layout: hidden categories were dropped before storing (1,200 kept)")
    cats = core.categories("live")
    t.eq(120, cats.Count(), "layout: 120 categories are listed")
    t.eq("xt:128", cats[0].id, "layout: household category order wins")
    t.eq("xt:127", cats[1].id, "layout: second arranged category")
    first = core.items("live", "xt:1")
    t.eq(8, first.Count(), "layout: hidden channels are removed from their category")
    t.eq(9000, first[0].number, "layout: number override applies")
    view = core.view("live")
    t.eq("xt:128", view[0].id, "layout: view applies the category order")
end sub
