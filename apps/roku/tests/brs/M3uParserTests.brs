' M3U parser tests. The fixture assertions mirror ConformanceTest."m3u fixture parses with stable ids" on Android.

function M3u_rows(catalog as Object) as Object
    rows = []
    for each category in catalog.categories
        for each ch in category.channels
            rows.Push([ch.id, ch.number, ch.name, ch.epgId, ch.logo])
        end for
    end for
    return rows
end function

sub M3u_runTests()
    fixture = Test_readJson("pkg:/shared/m3u.json")
    Test_check(fixture <> invalid, "m3u fixture loads")
    text = Test_joinLines(fixture.playlist)

    ' 1. Exact expectations of the shared fixture (ids, numbers, names, epg ids, logos, categories).
    catalog = M3uParser_parse(text)
    expectedCategories = fixture.expect.categories
    Test_equal(catalog.categories.Count(), expectedCategories.Count(), "category count")
    for c = 0 to expectedCategories.Count() - 1
        Test_equal(catalog.categories[c].name, expectedCategories[c].name, "category name " + Str(c).Trim())
        Test_equal(catalog.categories[c].channels.Count(), expectedCategories[c].channels.Count(), "channel count " + expectedCategories[c].name)
        for i = 0 to expectedCategories[c].channels.Count() - 1
            expected = expectedCategories[c].channels[i]
            ch = catalog.categories[c].channels[i]
            Test_equalRows([ch.id, ch.number, ch.name, ch.epgId, ch.logo], expected, "fixture " + expected[0])
        end for
    end for
    Test_equal(catalog.channelCount, 5, "channel count total")
    Test_equal(catalog.channels.Count(), 5, "flat channel list")

    ' 2. Rotated playlist keeps ids (ids never come from the stream URL) and the locator follows the rotation.
    rotate = fixture.rotatedPlaylistKeepsIds.replace
    rotated = M3uParser_parse(text.Replace(rotate.from, rotate.to))
    ids = []
    rotatedIds = []
    for each ch in catalog.channels
        ids.Push(ch.id)
    end for
    for each ch in rotated.channels
        rotatedIds.Push(ch.id)
    end for
    Test_equalRows(rotatedIds, ids, "rotation keeps ids")
    Test_check(Instr(1, catalog.locators["m3u:c1d64b2d4cb30f1b"], "SECRET-ONE") > 0, "locator holds the original URL")
    Test_check(Instr(1, rotated.locators["m3u:c1d64b2d4cb30f1b"], "SECRET-TWO") > 0, "locator follows the rotation")
    for each id in ids
        Test_check(Instr(1, id, "SECRET") = 0, "id has no URL secret " + id)
    end for

    ' 3. Incremental feeding: any chunk size gives the same catalog as a whole parse.
    expectedRows = M3u_rows(catalog)
    for each size in [1, 3, 7, 50, 400]
        parser = M3uParser_create()
        offset = 1
        while offset <= Len(text)
            parser.feed(Mid(text, offset, size))
            offset = offset + size
        end while
        chunked = parser.finish()
        Test_equal(chunked.categories.Count(), catalog.categories.Count(), "chunk " + Str(size).Trim() + " categories")
        rows = M3u_rows(chunked)
        Test_equal(rows.Count(), expectedRows.Count(), "chunk " + Str(size).Trim() + " rows")
        for i = 0 to rows.Count() - 1
            Test_equalRows(rows[i], expectedRows[i], "chunk " + Str(size).Trim() + " row " + Str(i).Trim())
        end for
    end for

    ' 4. CRLF, lone CR, case-insensitive EXTINF, blank lines and comments between EXTINF and URL.
    crlf = "#EXTM3U" + Chr(13) + Chr(10) + "#extinf:-1 tvg-id=""a"" group-title=""G"",Alpha" + Chr(13) + Chr(10) + "#EXTVLCOPT:x" + Chr(13) + Chr(10) + Chr(13) + Chr(10) + "HTTP://example.test/a" + Chr(13) + "#EXTINF:-1,Beta" + Chr(13) + "https://example.test/b" + Chr(13)
    r = M3uParser_parse(crlf)
    Test_equal(r.channelCount, 2, "crlf channel count")
    Test_equal(r.channels[0].name, "Alpha", "crlf first name")
    Test_equal(r.channels[1].name, "Beta", "crlf second name")
    Test_equal(r.categories[1].name, "Uncategorized", "crlf default category")

    ' 5. Tolerance: non-http locators and orphan URLs are skipped; EXTINF without a URL is dropped by the next EXTINF.
    messy = Test_joinLines([
        "#EXTM3U"
        "https://example.test/orphan"
        "#EXTINF:-1,Skipped"
        "rtmp://example.test/x"
        "#EXTINF:-1,Dropped"
        "#EXTINF:-1,Kept"
        "https://example.test/kept"
        "https://example.test/second-url-without-extinf"
    ])
    r = M3uParser_parse(messy)
    Test_equal(r.channelCount, 1, "messy channel count")
    Test_equal(r.channels[0].name, "Kept", "messy kept name")

    ' 6. Attributes: tvg-name fallback, blank name falls back to the id, tvg-chno parsing, logo scheme rules.
    attrs = Test_joinLines([
        "#EXTINF:-1 tvg-name=""Alpha"" group-title=""G"" tvg-chno="" 12 "" tvg-logo=""  http://img.example.test/a.png "","
        "https://example.test/1"
        "#EXTINF:-1 group-title=""G"" tvg-chno=""abc"" tvg-logo=""HTTPS://img.example.test/b.png"",Alpha"
        "https://example.test/2"
        "#EXTINF:-1 group-title=""G"" tvg-chno=""99999999999"","
        "https://example.test/3"
    ])
    r = M3uParser_parse(attrs)
    explicit = M3uParser_parse("#EXTINF:-1 group-title=""G"",Alpha" + Chr(10) + "https://example.test/x")
    Test_equal(r.channels[0].id, explicit.channels[0].id, "tvg-name resolves like an explicit name")
    Test_equal(r.channels[0].number, 12, "tvg-chno trimmed")
    Test_equal(r.channels[0].logo, "http://img.example.test/a.png", "logo trimmed")
    Test_equal(r.channels[1].id, explicit.channels[0].id + "#2", "duplicate gets #2")
    Test_equal(r.channels[1].number, invalid, "non numeric chno")
    Test_equal(r.channels[1].logo, invalid, "uppercase scheme logo is rejected like Android")
    Test_equal(r.channels[2].number, invalid, "chno overflow")
    Test_equal(r.channels[2].name, r.channels[2].id, "blank name falls back to the id")

    ' 7. Group names are case-sensitive but share the lower-cased fingerprint, exactly like Android.
    cased = M3uParser_parse("#EXTINF:-1 group-title=""News"",A" + Chr(10) + "https://example.test/1" + Chr(10) + "#EXTINF:-1 group-title=""news"",B" + Chr(10) + "https://example.test/2")
    Test_equal(cased.categories.Count(), 2, "case-sensitive groups")
    Test_equal(cased.categories[0].id, cased.categories[1].id, "same category id for names differing in case")

    ' 8. Cap: nothing past the limit is accepted.
    capped = M3uParser_create()
    capped.maxChannels = 2
    capped.feed(Test_joinLines(["#EXTINF:-1,A", "https://e.test/1", "#EXTINF:-1,B", "https://e.test/2", "#EXTINF:-1,C", "https://e.test/3"]))
    result = capped.finish()
    Test_equal(result.channelCount, 2, "cap stops at the limit")
    Test_equal(result.truncated, true, "cap reports truncation")
    Test_equal(M3uParser_create().maxChannels, 100000, "default cap is 100,000")

    ' 9. Ingest filter: hidden categories are dropped, ids of the others do not change.
    hidden = { names: ["Family"], isCategoryVisible: M3u_filterHidden }
    filtered = M3uParser_parse(text, hidden)
    Test_equal(filtered.categories.Count(), 2, "filtered categories")
    Test_equal(filtered.categories[0].name, "News", "filtered keeps News")
    Test_equal(filtered.categories[1].name, "Uncategorized", "filtered keeps Uncategorized")
    Test_equal(filtered.channels.Count(), 2, "filtered channels")
    Test_equal(filtered.locators.Count(), 2, "filtered locators are dropped too")
    Test_equal(filtered.channels[1].id, "m3u:d2bfc2ffab6f8295", "ids unchanged by the filter")
    Test_equal(filtered.channelCount, 5, "filtered items still count towards the cap")
    ' A duplicate tvg-id across a hidden and a visible group keeps the id it has without the filter.
    dup = Test_joinLines(["#EXTINF:-1 tvg-id=""x"" group-title=""Family"",One", "https://e.test/1", "#EXTINF:-1 tvg-id=""x"" group-title=""News"",Two", "https://e.test/2"])
    plain = M3uParser_parse(dup)
    onlyNews = M3uParser_parse(dup, hidden)
    Test_equal(onlyNews.channels[0].id, plain.channels[1].id, "filter does not shift duplicate ordinals")
end sub

function M3u_filterHidden(categoryId as String, categoryName as String) as Boolean
    for each hiddenName in m.names
        if hiddenName = categoryName then return false
    end for
    return true
end function
