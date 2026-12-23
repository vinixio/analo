' Xtream mapping tests over synthetic JSON (tests/fixtures/xtream_*.json). Expected ids follow XtreamClient.kt,
' XtreamVod.kt and XtreamSeries.kt.

function Xt_findCategory(result as Object, id as String) as Dynamic
    for each c in result.categories
        if c.id = id then return c
    end for
    return invalid
end function

function Xt_hideFilter(categoryId as String, categoryName as String) as Boolean
    return Left(categoryName, 6) <> "Hidden"
end function

sub Xt_runTests()
    cats = Test_readJson("pkg:/tests/fixtures/xtream_live_categories.json")
    streams = Test_readJson("pkg:/tests/fixtures/xtream_live_streams.json")
    Test_check(cats <> invalid and streams <> invalid, "xtream live fixtures load")

    ' Live: ids, groups in first-seen order, names, logos, numbers, epg ids.
    live = Xtream_mapLive(cats, streams)
    ids = []
    for each c in live.categories
        ids.Push(c.id)
    end for
    Test_equalRows(ids, ["xt:1", "xt:2", "xt:3", "xt:404", "xt:", "xt:4"], "live category order")
    news = Xt_findCategory(live, "xt:1")
    Test_equal(news.name, "News", "live category name")
    Test_equal(news.items.Count(), 2, "live News count")
    harbor = news.items[0]
    Test_equalRows([harbor.id, harbor.number, harbor.name, harbor.epgId, harbor.logo], ["xt:live:101", 1, "Harbor News", "harbor", "https://img.example.test/harbor.png"], "live Harbor News")
    family = Xt_findCategory(live, "xt:2")
    Test_equal(family.name, "Family", "numeric category_id maps by text")
    kids = family.items[0]
    Test_equalRows([kids.id, kids.number, kids.name, kids.epgId, kids.logo], ["xt:live:102", 2, "Sunny Kids", invalid, invalid], "live Sunny Kids (string num and id, blank epg, file logo)")
    blank = family.items[1]
    Test_equalRows([blank.id, blank.number, blank.name, blank.epgId, blank.logo], ["xt:live:103", invalid, "xt:live:103", invalid, invalid], "live blank name falls back to id")
    Test_equal(Xt_findCategory(live, "xt:3").items[0].logo, "http://img.example.test/pitch.png", "live http logo kept")
    Test_equal(Xt_findCategory(live, "xt:404").name, "Uncategorized", "unknown category is Uncategorized")
    Test_equal(Xt_findCategory(live, "xt:").items[0].id, "xt:live:106", "missing category_id groups under xt:")
    Test_equal(Xt_findCategory(live, "xt:4").name, "Uncategorized", "blank category name is Uncategorized")
    Test_equal(live.items.Count(), 8, "live item count (entries without stream_id are skipped)")
    Test_equal(live.locators.Count(), 0, "no locators without an endpoint")
    Test_check(Xt_findCategory(live, "xt:9") = invalid, "category without streams is not listed")

    ' Live: ingest filter and locators.
    endpoint = { server: "  https://panel.example.test:8080/  ", username: "user name", password: "p@ss/w+rd" }
    options = { isCategoryVisible: Xt_hideFilter, endpoint: endpoint }
    filtered = Xtream_mapLive(cats, streams, options)
    Test_check(Xt_findCategory(filtered, "xt:3") = invalid, "hidden live category dropped")
    Test_equal(filtered.items.Count(), 7, "filtered live item count")
    Test_check(filtered.locators["xt:live:104"] = invalid, "hidden item has no locator")
    Test_equal(filtered.locators["xt:live:101"], "https://panel.example.test:8080/live/user%20name/p%40ss%2Fw%2Brd/101.m3u8", "live locator encoding")
    Test_equal(filtered.locators["xt:live:a b+c/d"], "https://panel.example.test:8080/live/user%20name/p%40ss%2Fw%2Brd/a%20b%2Bc%2Fd.m3u8", "locator encodes the stream id")
    Test_check(Instr(1, filtered.items[0].id, "p@ss") = 0, "ids never contain credentials")

    ' Live: streams fetched per category are added incrementally.
    mapper = Xtream_createMapper("live", cats)
    mapper.addStreams([streams[0]])
    mapper.addStreams([streams[1]])
    mapper.addStreams("not an array")
    part = mapper.finish()
    Test_equal(part.categories.Count(), 2, "incremental live categories")
    Test_equal(part.items.Count(), 2, "incremental live items")

    ' Non-array answers map to nothing instead of crashing.
    Test_equal(Xtream_mapLive(invalid, invalid).items.Count(), 0, "invalid input gives an empty catalog")
    Test_equal(Xtream_mapLive({ user_info: { auth: 0 } }, { }).categories.Count(), 0, "rejected credentials object gives an empty catalog")

    ' VOD.
    vodCats = Test_readJson("pkg:/tests/fixtures/xtream_vod_categories.json")
    vodStreams = Test_readJson("pkg:/tests/fixtures/xtream_vod_streams.json")
    vod = Xtream_mapVod(vodCats, vodStreams, { endpoint: endpoint })
    drama = Xt_findCategory(vod, "xt:vod:10")
    Test_equal(drama.name, "Drama", "vod category name")
    m1 = drama.items[0]
    Test_equalRows([m1.id, m1.title, m1.durationMs, m1.year, m1.artwork], ["xt:vod:501", "Lighthouse Letters", 5400000, 2019, "https://img.example.test/lh.jpg"], "vod movie")
    m2 = drama.items[1]
    Test_equalRows([m2.id, m2.title, m2.durationMs, m2.year, m2.artwork], ["xt:vod:502", "Quiet Valley", invalid, 2021, invalid], "vod movie with zero duration and unsafe artwork")
    m3 = Xt_findCategory(vod, "xt:vod:11").items[0]
    Test_equalRows([m3.id, m3.title, m3.durationMs, m3.year], ["xt:vod:503", "xt:vod:503", invalid, invalid], "vod blank title and unparsable year")
    Test_equal(Xt_findCategory(vod, "xt:vod:").name, "Uncategorized", "vod without category")
    Test_equal(vod.locators["xt:vod:501"], "https://panel.example.test:8080/movie/user%20name/p%40ss%2Fw%2Brd/501.mkv", "vod locator with extension")
    Test_equal(vod.locators["xt:vod:502"], "https://panel.example.test:8080/movie/user%20name/p%40ss%2Fw%2Brd/502.m3u8x1", "vod extension keeps only letters and digits")
    Test_equal(vod.locators["xt:vod:503"], "https://panel.example.test:8080/movie/user%20name/p%40ss%2Fw%2Brd/503.mp4", "vod extension defaults to mp4")
    vodFiltered = Xtream_mapVod(vodCats, vodStreams, { isCategoryVisible: Xt_hideFilter })
    Test_check(Xt_findCategory(vodFiltered, "xt:vod:11") = invalid, "hidden vod category dropped")

    ' Series list.
    serCats = Test_readJson("pkg:/tests/fixtures/xtream_series_categories.json")
    serList = Test_readJson("pkg:/tests/fixtures/xtream_series.json")
    series = Xtream_mapSeries(serCats, serList)
    mini = Xt_findCategory(series, "xt:seriescat:20")
    Test_equal(mini.name, "Mini Series", "series category name")
    Test_equal(mini.items.Count(), 2, "series without id skipped")
    s1 = mini.items[0]
    Test_equalRows([s1.id, s1.title, s1.year, s1.artwork], ["xt:series:701", "Northern Lights", 2018, "https://img.example.test/nl.jpg"], "series")
    s2 = mini.items[1]
    Test_equalRows([s2.id, s2.year, s2.artwork], ["xt:series:702", 2005, invalid], "series releaseDate year and ftp cover")
    s3 = Xt_findCategory(series, "xt:seriescat:21").items[0]
    Test_equalRows([s3.id, s3.title, s3.year], ["xt:series:703", "xt:series:703", 1999], "series release_date fallback and blank title")
    Test_equal(series.locators.Count(), 0, "series list carries no locators")
    seriesFiltered = Xtream_mapSeries(serCats, serList, { isCategoryVisible: Xt_hideFilter })
    Test_check(Xt_findCategory(seriesFiltered, "xt:seriescat:21") = invalid, "hidden series category dropped")
end sub
