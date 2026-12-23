' ANALO catalog: tunable limits. Every number here is a starting value, not a measurement. The Phase 0 device spike
' (docs/ROKU.md section 10) measures real download speed, JSON parse time and memory, and these are then adjusted.
' Overrides: Catalog_create(overrides) merges its argument over these defaults.

function Catalog_defaults() as Object
    return {
        ' Network
        maxInFlight: 2                    ' concurrent requests (ROKU.md: limit of 2)
        categoryListTimeoutMs: 30000
        streamListTimeoutMs: 90000        ' one category of streams
        playlistTimeoutMs: 300000         ' a whole M3U playlist
        maxCategoryListBytes: 4194304     ' 4 MB
        maxStreamListBytes: 16777216      ' 16 MB per response (a whole-catalog answer from a panel that ignores category_id)
        maxPlaylistBytes: 67108864        ' 64 MB
        retries: 1                        ' extra attempts for timeout, network and server errors
        chunkBytes: 65536                 ' block size when reading a file
        tmpDir: "tmp:/"                   ' downloads, deleted after parsing
        ' Cache
        snapshotDir: "cachefs:/"          ' compact catalog snapshots (the Registry is never used for this)
        snapshotTtlSec: 21600             ' 6 hours; older snapshots are served stale and refreshed
        refreshStale: true
        ' Loading policy: sections whose categories are all fetched in the background. The others load a category when
        ' the UI asks for it. Movies and series stay on demand by default because their lists can be much larger than live.
        backgroundSections: ["live"]
        ' Memory model (ESTIMATE, not measured): bytes charged per item record on top of its string lengths.
        itemOverheadBytes: 160
        locatorOverheadBytes: 64
        ' Catalog cap (Android M3uParser: 100,000)
        maxItemsEstimateWarn: 50000
    }
end function

' The three catalog sections. layoutKind is the CatalogLayout section; mapperKind is the XtreamMapper kind.
function Catalog_sectionDefs() as Object
    return {
        live: { key: "live", mapperKind: "live", catAction: "get_live_categories", streamAction: "get_live_streams", catPrefix: "xt:" }
        movies: { key: "movies", mapperKind: "vod", catAction: "get_vod_categories", streamAction: "get_vod_streams", catPrefix: "xt:vod:" }
        series: { key: "series", mapperKind: "series", catAction: "get_series_categories", streamAction: "get_series", catPrefix: "xt:seriescat:" }
    }
end function

function Catalog_sectionKeys() as Object
    return ["live", "movies", "series"]
end function

' Persisted item schema per section (field, isInteger). Order is the column order of the snapshot.
function Catalog_itemSchema(sectionKey as String) as Object
    if sectionKey = "live" then return [["id", false], ["number", true], ["name", false], ["epgId", false], ["logo", false]]
    if sectionKey = "movies" then return [["id", false], ["title", false], ["durationMs", true], ["year", true], ["artwork", false]]
    return [["id", false], ["title", false], ["year", true], ["artwork", false]]
end function
