' Layout specs. Cases 1 to 11 replicate core/domain CatalogLayoutTest.kt one for one; the rest cover the Roku
' decoder (SyncCodec.decodeLayout rules), the ingest filter and the "never mutate the source" guarantee.

function L_ch(n as Integer, number as Dynamic) as Object
    return { id: "c" + S(n), number: number, name: "Channel " + S(n), epgId: invalid, logo: invalid }
end function

function L_news() as Object
    return { id: "news", name: "News", items: [L_ch(1, 1), L_ch(2, 2), L_ch(3, 3)] }
end function

function L_kids() as Object
    return { id: "kids", name: "Kids", items: [L_ch(4, 4), L_ch(5, 5)] }
end function

function L_source() as Object
    return [L_news(), L_kids()]
end function

function L_itemIds(c as Object) as Object
    return Fake_ids(c.items)
end function

function L_numbers(cats as Object) as Object
    out = {}
    for each c in cats
        for each it in c.items
            out[it.id] = it.number
        end for
    end for
    return out
end function

function L_allChannels(cats as Object) as Object
    out = []
    for each c in cats
        for each it in c.items
            out.Push(it)
        end for
    end for
    return out
end function

function L_uniqueNumbers(numbers as Object) as Boolean
    seen = {}
    for each k in numbers
        n = numbers[k]
        if n <> invalid then
            if seen[S(n)] <> invalid then return false
            seen[S(n)] = true
        end if
    end for
    return true
end function

sub SpecLayout(t as Object)
    t.begin("layout")
    source = L_source()
    empty = CatalogLayout_empty()

    ' 1. an empty layout changes nothing
    t.ok(CatalogLayout_isEmpty(empty), "empty layout is empty")
    t.eq(FormatJson(source), FormatJson(CatalogLayout_applyLive(empty, L_source())), "empty layout changes nothing")

    ' 2. hidden categories and channels disappear
    layout = CatalogLayout_setItemsHidden(CatalogLayout_setCategoryHidden(empty, "live", "kids", true), "live", ["c2"], true)
    out = CatalogLayout_applyLive(layout, L_source())
    t.eq(["news"], Fake_ids(out), "hidden category disappears")
    t.eq(["c1", "c3"], L_itemIds(out[0]), "hidden channel disappears")

    ' 3. showing a category again restores its channels' own state
    hidden = CatalogLayout_setCategoryHidden(CatalogLayout_setItemsHidden(empty, "live", ["c4"], true), "live", "kids", true)
    shown = CatalogLayout_applyLive(CatalogLayout_setCategoryHidden(hidden, "live", "kids", false), L_source())
    t.eq(["c5"], L_itemIds(shown[1]), "showing a category keeps item-level hiding")

    ' 4. setAllHidden hides and shows a whole category with its items
    kidsIds = ["c4", "c5"]
    all = CatalogLayout_setAllHidden(empty, "live", "kids", kidsIds, true)
    t.eq(["news"], Fake_ids(CatalogLayout_applyLive(all, L_source())), "setAllHidden hides the category")
    back = CatalogLayout_setAllHidden(all, "live", "kids", kidsIds, false)
    t.eq(FormatJson(source), FormatJson(CatalogLayout_applyLive(back, L_source())), "setAllHidden false restores everything")

    ' 5. arranged order comes first and new content is appended
    arranged = CatalogLayout_withItemOrder(CatalogLayout_withCategoryOrder(empty, "live", ["kids"]), "live", "news", ["c3", "c1"])
    out = CatalogLayout_applyLive(arranged, L_source())
    t.eq(["kids", "news"], Fake_ids(out), "arranged category order first")
    t.eq(["c3", "c1", "c2"], L_itemIds(out[1]), "unarranged channel stays after the arranged ones")
    grown = L_news()
    grown.items.Push(L_ch(9, 9))
    out = CatalogLayout_applyLive(arranged, [grown, L_kids()])
    t.eq(["c3", "c1", "c2", "c9"], L_itemIds(out[1]), "a channel that appears later is appended, never lost")

    ' 6. numbers override the source and can number channels that had none
    noNumber = { id: "m3u", name: "M3U", items: [L_ch(7, invalid)] }
    nl = CatalogLayout_empty()
    nl.numbers["c1"] = 101
    nl.numbers["c7"] = 7
    out = CatalogLayout_applyLive(nl, [L_news(), noNumber])
    t.eq(101, out[0].items[0].number, "number override")
    t.eq(2, out[0].items[1].number, "source number kept")
    t.eq(7, out[1].items[0].number, "number for a channel that had none")

    ' 7. assigning a free number just sets it
    chans = L_allChannels(source)
    change = CatalogLayout_assignNumber(empty, chans, "c1", 50)
    t.ok(change <> invalid, "assign free number returns a change")
    t.eq(invalid, change.swappedWith, "free number swaps nothing")
    t.eq(50, change.layout.numbers["c1"], "free number is set")

    ' 8. assigning a taken number swaps with its owner
    change = CatalogLayout_assignNumber(empty, chans, "c1", 4)
    t.eq("c4", change.swappedWith, "taken number swaps with its owner")
    nums = L_numbers(CatalogLayout_applyLive(change.layout, L_source()))
    t.eq(4, nums["c1"], "c1 takes 4")
    t.eq(1, nums["c4"], "c4 takes 1")
    t.ok(L_uniqueNumbers(nums), "numbers stay unique after the swap")

    ' 9. swap works on top of an earlier override and keeps numbers unique
    first = CatalogLayout_assignNumber(empty, chans, "c1", 4).layout
    second = CatalogLayout_assignNumber(first, chans, "c2", 4)
    t.eq("c1", second.swappedWith, "second swap finds the earlier override")
    nums = L_numbers(CatalogLayout_applyLive(second.layout, L_source()))
    t.eq(4, nums["c2"], "c2 takes 4")
    t.ok(L_uniqueNumbers(nums), "numbers stay unique after two swaps")
    same = CatalogLayout_assignNumber(empty, chans, "c1", 1)
    t.eq(invalid, same.swappedWith, "assigning the current number changes nothing")
    t.ok(CatalogLayout_isEmpty(same.layout), "assigning the current number leaves the layout empty")

    ' 10. invalid numbers and unknown channels are refused
    t.eq(invalid, CatalogLayout_assignNumber(empty, chans, "c1", 0), "number 0 refused")
    t.eq(invalid, CatalogLayout_assignNumber(empty, chans, "c1", 10000), "number 10000 refused")
    t.eq(invalid, CatalogLayout_assignNumber(empty, chans, "nope", 5), "unknown channel refused")
    t.ok(CatalogLayout_assignNumber(empty, chans, "c1", 9999) <> invalid, "number 9999 accepted")

    ' 11. sorting by number keeps numberless channels at the end
    list = [L_ch(1, 30), L_ch(2, invalid), L_ch(3, 10), L_ch(4, invalid)]
    t.eq(["c3", "c1", "c2", "c4"], CatalogLayout_sortedByNumber(empty, list), "sorted by number, numberless last and stable")

    ' reset order keeps hiding and numbers
    base = CatalogLayout_empty()
    base.numbers["c1"] = 9
    lay = CatalogLayout_resetOrder(CatalogLayout_setCategoryHidden(CatalogLayout_withCategoryOrder(base, "live", ["kids"]), "live", "news", true), "live", invalid)
    t.eq(0, lay.live.categoryOrder.Count(), "reset order clears the order")
    t.ok(lay.live.hiddenCategories.DoesExist("news"), "reset order keeps hidden categories")
    t.eq(9, lay.numbers["c1"], "reset order keeps numbers")
    t.eq(0, CatalogLayout_resetNumbers(lay, invalid).numbers.Count(), "reset numbers clears them")

    ' sections are independent; movies and series apply the same rules without numbers
    vod = [{ id: "xt:vod:1", name: "A", items: [{ id: "xt:vod:10", title: "T1" }, { id: "xt:vod:11", title: "T2" }] }]
    ml = CatalogLayout_setItemsHidden(empty, "movies", ["xt:vod:10"], true)
    t.eq(["xt:vod:11"], Fake_ids(CatalogLayout_applyMovies(ml, vod)[0].items), "movies hide items")
    t.eq(2, CatalogLayout_applySeries(ml, vod)[0].items.Count(), "series layout is separate from movies")

    ' the parser stream names the array "channels"; the key is configurable
    m3u = [{ id: "g", name: "G", channels: [L_ch(1, 1), L_ch(2, 2)] }]
    out = CatalogLayout_applyLive(CatalogLayout_setItemsHidden(empty, "live", ["c1"], true), m3u, "channels")
    t.eq(["c2"], Fake_ids(out[0].channels), "applyLive works on the M3U parser's channels key")

    ' arranging never mutates the source arrays or records, even with number overrides
    src = L_source()
    before = FormatJson(src)
    nl2 = CatalogLayout_empty()
    nl2.numbers["c1"] = 77
    CatalogLayout_applyLive(CatalogLayout_withItemOrder(nl2, "live", "news", ["c3"]), src)
    t.eq(before, FormatJson(src), "applying a layout does not mutate the source")

    ' items that are not touched are shared, not copied (memory)
    src = L_source()
    out = CatalogLayout_applyLive(CatalogLayout_setItemsHidden(empty, "live", ["c1"], true), src)
    src[0].items[1].probe = "shared"
    t.eq("shared", out[0].items[0].probe, "untouched items are the same records (no copy)")

    ' ids are case sensitive
    cs = CatalogLayout_setItemsHidden(empty, "live", ["C1"], true)
    t.eq(3, CatalogLayout_applyLive(cs, L_source())[0].items.Count(), "ids are case sensitive")

    ' ingest filter
    f = CatalogLayout_ingestFilter(CatalogLayout_setCategoryHidden(empty, "live", "xt:2", true), "live")
    t.ok(f.isCategoryVisible("xt:1", "A"), "ingest filter keeps visible categories")
    t.ok(not f.isCategoryVisible("xt:2", "B"), "ingest filter drops hidden categories")
    mapped = Xtream_mapLive([{ category_id: "1", category_name: "A" }, { category_id: "2", category_name: "B" }], [{ stream_id: 1, name: "x", category_id: "1" }, { stream_id: 2, name: "y", category_id: "2" }], f)
    t.eq(["xt:1"], Fake_ids(mapped.categories), "mapper drops the hidden category at ingest")
end sub

sub SpecLayoutCodec(t as Object)
    t.begin("layout-decode")
    ok = CatalogLayout_fromJson("{}")
    t.ok(ok <> invalid and CatalogLayout_isEmpty(ok), "missing sections decode as empty")
    json = FormatJson({ live: { hc: ["c9"], hi: ["xt:live:3", "xt:live:1"], co: ["c2", "c1"], io: { c1: ["xt:live:2", "xt:live:1", "xt:live:2"] } }, movies: { hi: ["xt:vod:5"] }, series: { hc: ["s1"] }, num: { "xt:live:2": 105, "xt:live:1": 7 } })
    l = CatalogLayout_fromJson(json)
    t.ok(l <> invalid, "full layout decodes")
    if l <> invalid then
        t.ok(l.live.hiddenCategories.DoesExist("c9"), "hidden category decoded")
        t.ok(l.live.hiddenItems.DoesExist("xt:live:3") and l.live.hiddenItems.DoesExist("xt:live:1"), "hidden items decoded")
        t.eq(["c2", "c1"], l.live.categoryOrder, "category order decoded")
        t.eq(["xt:live:2", "xt:live:1"], l.live.itemOrder["c1"], "item order decoded and de-duplicated")
        t.ok(l.movies.hiddenItems.DoesExist("xt:vod:5"), "movies section decoded")
        t.ok(l.series.hiddenCategories.DoesExist("s1"), "series section decoded")
        t.eq(105, l.numbers["xt:live:2"], "numbers decoded")
    end if
    t.eq(invalid, CatalogLayout_fromJson("not json"), "not json is rejected")
    t.eq(invalid, CatalogLayout_fromJson("[]"), "a non-object is rejected")
    t.eq(invalid, CatalogLayout_fromJson("{" + Chr(34) + "live" + Chr(34) + ":" + Chr(34) + "x" + Chr(34) + "}"), "a non-object section is rejected")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ live: { hi: [1] } })), "non-string ids are rejected")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ live: { hi: [""] } })), "empty ids are rejected")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ num: { a: 0 } })), "number 0 is rejected")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ num: { a: 10000 } })), "number 10000 is rejected")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ num: { a: "7" } })), "a string number is rejected")
    t.ok(CatalogLayout_fromJson(FormatJson({ num: { a: 7 } })) <> invalid, "number 7 is accepted")
    ids = []
    for i = 0 to 60000
        ids.Push("i" + S(i))
    end for
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ live: { hi: ids } })), "more than 60,000 ids is rejected")
    long = String(257, "a")
    t.eq(invalid, CatalogLayout_fromJson(FormatJson({ live: { hi: [long] } })), "ids longer than 256 chars are rejected")
end sub
