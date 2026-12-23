' ANALO app: series detail (get_series_info) for Xtream sources. Port of core/providers XtreamSeries.loadDetail.
' Plain BrightScript. Episode ids are xt:episode:<id>; the playable URL is rebuilt from the credentials and never stored in
' the detail (locators are returned separately, in memory only).

' The request for one series. rawId is the numeric part of xt:series:<id>.
function SeriesDetail_request(config as object, seriesContentId as string) as dynamic
    if config.type <> "xtream" then return invalid
    rawId = seriesContentId
    if Left(rawId, 10) = "xt:series:" then rawId = Mid(rawId, 11)
    if rawId = "" then return invalid
    base = config.server.Trim()
    while Right(base, 1) = "/"
        base = Left(base, Len(base) - 1)
    end while
    url = base + "/player_api.php?username=" + Providers_pathEncode(config.username) + "&password=" + Providers_pathEncode(config.password) + "&action=get_series_info&series_id=" + Providers_pathEncode(rawId)
    return { url: url, timeoutMs: 30000, maxBytes: 8388608 }
end function

' Maps the JSON body. Returns { ok, detail: { seasons: [{number, episodes: [...]}], info }, locators: { id: url } } or
' { ok: false }. episode: { id, seriesId, seasonNumber, number, title, durationMs }.
function SeriesDetail_map(body as dynamic, config as object, seriesContentId as string) as object
    if body = invalid or body = "" then return { ok: false }
    root = ParseJson(body)
    if root = invalid or Type(root) <> "roAssociativeArray" then return { ok: false }
    flat = []
    node = root.episodes
    if Type(node) = "roAssociativeArray" then
        for each key in node
            list = node[key]
            if Type(list) = "roArray" then
                for each e in list
                    flat.Push({ season: Val(key), entry: e })
                end for
            end if
        end for
    else if Type(node) = "roArray" then
        for each entry in node
            if Type(entry) = "roArray" then
                for each e in entry
                    flat.Push({ season: invalid, entry: e })
                end for
            else
                flat.Push({ season: invalid, entry: entry })
            end if
        end for
    end if
    base = config.server.Trim()
    while Right(base, 1) = "/"
        base = Left(base, Len(base) - 1)
    end while
    seen = {}
    episodes = []
    locators = {}
    for each f in flat
        o = f.entry
        if Type(o) = "roAssociativeArray" then
            eid = Providers_jsonText(o.id)
            if eid <> invalid and not seen.DoesExist(eid) then
                seen[eid] = true
                id = "xt:episode:" + eid
                seasonNo = Providers_toIntOrInvalid(Providers_jsonText(o.season))
                if seasonNo = invalid then seasonNo = f.season
                if seasonNo = invalid or seasonNo = 0 then seasonNo = 1
                number = Providers_toIntOrInvalid(Providers_jsonText(o.episode_num))
                if number = invalid then number = 0
                title = Providers_jsonText(o.title)
                if title = invalid or title.Trim() = "" then title = id
                durationMs = invalid
                if Type(o.info) = "roAssociativeArray" then
                    secs = Providers_toIntOrInvalid(Providers_jsonText(o.info.duration_secs))
                    if secs <> invalid and secs > 0 then durationMs = secs * 1000
                end if
                episodes.Push({ id: id, seriesId: seriesContentId, seasonNumber: seasonNo, number: number, title: title, durationMs: durationMs })
                ext = Xtream_alnum(Providers_jsonText(o.container_extension))
                if ext = "" then ext = "mp4"
                locators[id] = base + "/series/" + Providers_pathEncode(config.username) + "/" + Providers_pathEncode(config.password) + "/" + Providers_pathEncode(eid) + "." + ext
            end if
        end if
    end for
    seasons = AnaloVod_groupSeasons(episodes)
    info = {}
    if Type(root.info) = "roAssociativeArray" then
        ri = root.info
        plot = Providers_jsonText(ri.plot)
        if plot <> invalid then info.plot = plot
        cast = Providers_jsonText(ri.cast)
        if cast <> invalid then info.cast = cast
        director = Providers_jsonText(ri.director)
        if director <> invalid then info.director = director
        genre = Providers_jsonText(ri.genre)
        if genre <> invalid then info.genre = genre
        rating = Providers_jsonText(ri.rating)
        if rating <> invalid then info.rating = rating
        rel = Providers_jsonText(ri.releaseDate)
        if rel = invalid then rel = Providers_jsonText(ri.release_date)
        if rel <> invalid then info.releaseDate = rel
    end if
    return { ok: true, detail: { seasons: seasons, info: info }, locators: locators }
end function
