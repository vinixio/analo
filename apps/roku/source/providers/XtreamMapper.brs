' ANALO providers: Xtream Codes response mapping. Pure functions over JSON that is already parsed (ParseJson output:
' roArray / roAssociativeArray). Mirrors XtreamClient.kt, XtreamVod.kt and XtreamSeries.kt.
'
' NO NETWORKING HERE. The HTTP layer (a Task, see docs/ROKU.md section 2) must provide:
'   * GET {server}/player_api.php?username=U&password=P&action=<action>[&category_id=N] over HTTPS or HTTP, with the
'     body returned as text (or a stream of text chunks) and the HTTP status; credentials are percent-encoded in
'     the query and never logged;
'   * actions: get_live_categories, get_live_streams, get_vod_categories, get_vod_streams, get_series_categories,
'     get_series (series detail and movie info are out of scope of this stream);
'   * ParseJson of each body. Android treats a non-array answer (rejected credentials) as Unauthorized and a body
'     that does not parse as Malformed; VOD and series failures must not fail the live import.
'
' Usage:
'     mapper = Xtream_createMapper("live", categoriesJson, options)
'     mapper.addStreams(streamsJson)      ' once, or once per category when streams are fetched per category
'     result = mapper.finish()            ' { categories, items, locators }
' or the one-shot helpers Xtream_mapLive / Xtream_mapVod / Xtream_mapSeries.
'
' kind: "live" | "vod" | "series"
'   live:   category xt:<category_id>,           item xt:live:<stream_id>,   { id, number, name, epgId, logo }
'   vod:    category xt:vod:<category_id>,       item xt:vod:<stream_id>,    { id, title, durationMs, year, artwork }
'   series: category xt:seriescat:<category_id>, item xt:series:<series_id>, { id, title, year, artwork }
' Channel.logo comes from stream_icon; only http(s) URLs are kept. Categories appear in the order their first
' item appears in the streams, and a category without items is not listed, as on Android. A blank or unknown
' category name becomes "Uncategorized".
'
' options (all optional):
'     isCategoryVisible: function(categoryId as String, categoryName as String) as Boolean
'         Ingest filter, called once per category as a method of the options object. Items of a category that
'         returns false are dropped before they are stored.
'     endpoint: { server, username, password }
'         When present, result.locators maps content id -> stream URL exactly as Android builds it
'         (live: {server}/live/U/P/<id>.m3u8, vod: {server}/movie/U/P/<id>.<ext>). Secret-bearing: never log it.
'         Series have no locator in the list (episodes are resolved on demand).
'         Without endpoint, locators is empty and the caller builds URLs later.

function Xtream_createMapper(kind as String, categoriesJson as Dynamic, options = invalid as Dynamic) as Object
    mapper = {
        kind: kind
        options: options
        names: {}
        groups: {}
        groupOrder: []
        locators: {}
        count: 0
        addStreams: Xtream_addStreams
        finish: Xtream_finish
        groupFor: Xtream_groupFor
        buildItem: Xtream_buildItem
    }
    mapper.names.SetModeCaseSensitive()
    mapper.groups.SetModeCaseSensitive()
    mapper.locators.SetModeCaseSensitive()
    if Type(categoriesJson) = "roArray" then
        for each entry in categoriesJson
            if Type(entry) = "roAssociativeArray" then
                cid = Providers_jsonText(entry.category_id)
                if cid = invalid then cid = ""
                cname = Providers_jsonText(entry.category_name)
                if cname = invalid then cname = ""
                mapper.names[cid] = cname
            end if
        end for
    end if
    return mapper
end function

function Xtream_mapLive(categoriesJson as Dynamic, streamsJson as Dynamic, options = invalid as Dynamic) as Object
    mapper = Xtream_createMapper("live", categoriesJson, options)
    mapper.addStreams(streamsJson)
    return mapper.finish()
end function

function Xtream_mapVod(categoriesJson as Dynamic, streamsJson as Dynamic, options = invalid as Dynamic) as Object
    mapper = Xtream_createMapper("vod", categoriesJson, options)
    mapper.addStreams(streamsJson)
    return mapper.finish()
end function

function Xtream_mapSeries(categoriesJson as Dynamic, seriesJson as Dynamic, options = invalid as Dynamic) as Object
    mapper = Xtream_createMapper("series", categoriesJson, options)
    mapper.addStreams(seriesJson)
    return mapper.finish()
end function

' Adds one parsed JSON array of streams. A non-array is ignored (the HTTP layer decides whether that is an error).
sub Xtream_addStreams(streamsJson as Dynamic)
    if Type(streamsJson) <> "roArray" then return
    for each entry in streamsJson
        if Type(entry) = "roAssociativeArray" then
            cid = Providers_jsonText(entry.category_id)
            if cid = invalid then cid = ""
            group = m.groupFor(cid)
            item = m.buildItem(entry, group)
            if item <> invalid then
                m.count = m.count + 1
                if group.visible then group.items.Push(item)
            end if
        end if
    end for
end sub

function Xtream_finish() as Object
    categories = []
    items = []
    for each key in m.groupOrder
        group = m.groups[key]
        if group.visible then
            categories.Push({ id: group.id, name: group.name, items: group.items })
            for each item in group.items
                items.Push(item)
            end for
        end if
    end for
    return { categories: categories, items: items, locators: m.locators, itemCount: m.count }
end function

function Xtream_groupFor(cid as String) as Object
    group = m.groups[cid]
    if group = invalid then
        prefix = "xt:"
        if m.kind = "vod" then prefix = "xt:vod:"
        if m.kind = "series" then prefix = "xt:seriescat:"
        id = prefix + cid
        name = m.names[cid]
        if name = invalid or name.Trim() = "" then name = "Uncategorized"
        visible = true
        if m.options <> invalid then
            if m.options.isCategoryVisible <> invalid then visible = m.options.isCategoryVisible(id, name)
        end if
        group = { id: id, name: name, visible: visible, items: [] }
        m.groups[cid] = group
        m.groupOrder.Push(cid)
    end if
    return group
end function

' Returns the compact item record, or invalid when the entry has no id (Android skips it). Registers the locator
' when the group is visible and an endpoint was given.
function Xtream_buildItem(o as Object, group as Object) as Dynamic
    if m.kind = "live" then
        return Xtream_buildLive(m, o, group)
    else if m.kind = "vod" then
        return Xtream_buildVod(m, o, group)
    end if
    return Xtream_buildSeries(o)
end function

function Xtream_buildLive(mapper as Object, o as Object, group as Object) as Dynamic
    streamId = Providers_jsonText(o.stream_id)
    if streamId = invalid then return invalid
    id = "xt:live:" + streamId
    name = Providers_jsonText(o.name)
    if name = invalid or name.Trim() = "" then name = id
    epgId = Providers_jsonText(o.epg_channel_id)
    if epgId <> invalid then
        epgId = epgId.Trim()
        if epgId = "" then epgId = invalid
    end if
    logo = invalid
    icon = Providers_jsonText(o.stream_icon)
    if icon <> invalid then logo = Providers_httpOrInvalid(icon)
    number = Providers_toIntOrInvalid(Providers_jsonText(o.num))
    if group.visible and Xtream_hasEndpoint(mapper) then
        mapper.locators[id] = Xtream_base(mapper) + "/live/" + Providers_pathEncode(mapper.options.endpoint.username) + "/" + Providers_pathEncode(mapper.options.endpoint.password) + "/" + Providers_pathEncode(streamId) + ".m3u8"
    end if
    return { id: id, number: number, name: name, epgId: epgId, logo: logo }
end function

function Xtream_buildVod(mapper as Object, o as Object, group as Object) as Dynamic
    streamId = Providers_jsonText(o.stream_id)
    if streamId = invalid then return invalid
    id = "xt:vod:" + streamId
    title = Providers_jsonText(o.name)
    if title = invalid or title.Trim() = "" then title = id
    year = Xtream_year(Providers_jsonText(o.year))
    durationMs = invalid
    seconds = Providers_toIntOrInvalid(Providers_jsonText(o.duration_secs))
    if seconds <> invalid then
        if seconds > 0 then durationMs = seconds * 1000
    end if
    artwork = invalid
    icon = Providers_jsonText(o.stream_icon)
    if icon <> invalid then artwork = Providers_httpOrInvalid(icon)
    if group.visible and Xtream_hasEndpoint(mapper) then
        ext = Xtream_alnum(Providers_jsonText(o.container_extension))
        if ext = "" then ext = "mp4"
        mapper.locators[id] = Xtream_base(mapper) + "/movie/" + Providers_pathEncode(mapper.options.endpoint.username) + "/" + Providers_pathEncode(mapper.options.endpoint.password) + "/" + Providers_pathEncode(streamId) + "." + ext
    end if
    return { id: id, title: title, durationMs: durationMs, year: year, artwork: artwork }
end function

function Xtream_buildSeries(o as Object) as Dynamic
    seriesId = Providers_jsonText(o.series_id)
    if seriesId = invalid then return invalid
    id = "xt:series:" + seriesId
    title = Providers_jsonText(o.name)
    if title = invalid or title.Trim() = "" then title = id
    rawYear = Providers_jsonText(o.year)
    if rawYear = invalid then rawYear = Providers_jsonText(o.releaseDate)
    if rawYear = invalid then rawYear = Providers_jsonText(o.release_date)
    cover = Providers_jsonText(o.cover)
    artwork = invalid
    if cover <> invalid then artwork = Providers_httpOrInvalid(cover)
    return { id: id, title: title, year: Xtream_year(rawYear), artwork: artwork }
end function

' take(4).toIntOrNull()
function Xtream_year(raw as Dynamic) as Dynamic
    if raw = invalid then return invalid
    return Providers_toIntOrInvalid(Left(raw, 4))
end function

function Xtream_alnum(raw as Dynamic) as String
    if raw = invalid then return ""
    out = ""
    for i = 1 to Len(raw)
        c = Asc(Mid(raw, i, 1))
        if (c >= 48 and c <= 57) or (c >= 65 and c <= 90) or (c >= 97 and c <= 122) then out = out + Chr(c)
    end for
    return out
end function

function Xtream_hasEndpoint(mapper as Object) as Boolean
    if mapper.options = invalid then return false
    return mapper.options.endpoint <> invalid
end function

' server.trim().trimEnd('/')
function Xtream_base(mapper as Object) as String
    base = mapper.options.endpoint.server.Trim()
    while Right(base, 1) = "/"
        base = Left(base, Len(base) - 1)
    end while
    return base
end function
