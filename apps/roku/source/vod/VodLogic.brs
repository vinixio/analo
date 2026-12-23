' ANALO VOD: pure browse and detail logic. Mirrors core/domain SeriesProgress.kt (SeriesContinueWatching.pick) and the
' decisions made by apps/android DetailScreen.kt / SeriesDetailScreen.kt. No SceneGraph, registry or network calls.
'
' Shapes (plain associative arrays):
'   item (movie):  { id, title, durationMs, year, artwork }      item (series): { id, title, year, artwork }
'   category:      { id, name, items: [item] }   (already filtered for the active profile; see Authorization)
'   episode:       { id, seriesId, seasonNumber, number, title, durationMs }
'   detail:        { seasons: [{ number, episodes: [episode] }], info: { plot, cast, director, genre, country,
'                    releaseDate, durationMs, rating, backdrops: [url], cover } }   (every info field optional)
'   progress:      { positionMs, maxPositionMs, durationMs, status: "InProgress"|"Completed", lastPlayedAt, hidden }
'   progress map:  { <content id>: progress }

' Categories that can be shown: non-empty ones only (a profile never sees an empty tab), in the given order.
function AnaloVod_visibleCategories(categories as Dynamic) as Object
    out = []
    if not Analo_Type_isArray(categories) then return out
    for each c in categories
        if Analo_Type_isMap(c) then
            if Analo_Type_isArray(c.items) then
                if c.items.Count() > 0 then out.Push(c)
            end if
        end if
    end for
    return out
end function

' Items of one category capped to `cap` (a low-end Roku builds one ContentNode per item, so the grid never holds an
' unbounded list). Returns { items, total, truncated }.
function AnaloVod_pageItems(category as Dynamic, cap as Integer) as Object
    if not Analo_Type_isMap(category) then return { items: [], total: 0, truncated: false }
    all = category.items
    if not Analo_Type_isArray(all) then return { items: [], total: 0, truncated: false }
    total = all.Count()
    if total <= cap then return { items: all, total: total, truncated: false }
    items = []
    for i = 0 to cap - 1
        items.Push(all[i])
    end for
    return { items: items, total: total, truncated: true }
end function

' Index of the item with this id in the list, or -1. Used to restore focus after returning from a detail page.
function AnaloVod_indexOfId(items as Object, id as Dynamic) as Integer
    if not Analo_Type_isString(id) then return -1
    for i = 0 to items.Count() - 1
        if items[i].id = id then return i
    end for
    return -1
end function

' { categoryIndex, itemIndex } of the item across categories, or invalid (focus restore picks the nearest valid tab).
function AnaloVod_locateItem(categories as Object, id as Dynamic) as Dynamic
    for ci = 0 to categories.Count() - 1
        idx = AnaloVod_indexOfId(categories[ci].items, id)
        if idx >= 0 then return { categoryIndex: ci, itemIndex: idx }
    end for
    return invalid
end function

' ---------------------------------------------------------------- movies

' Detail-page action state for a movie (Android DetailScreen). Resume decisions use the movie's own duration (as
' ResumePolicy.decide(progress, movie.durationMs)); displayed duration falls back to the info block's.
' Returns { resume, positionMs, fraction (float or invalid), progressKey, progressArgs, watched, durationMs }.
function AnaloVod_movieAction(movie as Object, info as Dynamic, progress as Dynamic) as Object
    decision = Analo_Progress_resumeDecision(progress, movie.durationMs)
    duration = movie.durationMs
    if not Analo_Type_isNumber(duration) then
        if Analo_Type_isMap(info) then duration = info.durationMs
    end if
    r = { resume: false, positionMs: 0, fraction: invalid, progressKey: invalid, progressArgs: [], watched: false, durationMs: duration }
    if Analo_Type_isMap(progress) then r.watched = (progress.status = "Completed")
    if decision.type = "Resume" then
        r.resume = true
        r.positionMs = decision.positionMs
        if Analo_Type_isNumber(duration) then
            if duration > 0 then r.fraction = AnaloVod_clamp01(decision.positionMs / duration)
            r.progressKey = "detail_progress_min"
            r.progressArgs = [AnaloVod_minutes(decision.positionMs), AnaloVod_minutes(duration)]
        else
            r.progressKey = "detail_progress_only"
            r.progressArgs = [AnaloVod_formatClock(decision.positionMs)]
        end if
    end if
    return r
end function

function AnaloVod_clamp01(v as Dynamic) as Float
    if v < 0 then return 0.0
    if v > 1 then return 1.0
    return v * 1.0
end function

' Year shown on a detail page: the item's own, else the release date's.
function AnaloVod_detailYear(item as Object, info as Dynamic) as Dynamic
    if Analo_Type_isNumber(item.year) then return item.year
    if Analo_Type_isMap(info) then return AnaloVod_yearFromDate(info.releaseDate)
    return invalid
end function

' ---------------------------------------------------------------- series

function AnaloVod_episodes(detail as Dynamic) as Object
    out = []
    if not Analo_Type_isMap(detail) then return out
    if not Analo_Type_isArray(detail.seasons) then return out
    for each s in detail.seasons
        if Analo_Type_isArray(s.episodes) then
            for each e in s.episodes
                out.Push(e)
            end for
        end if
    end for
    return out
end function

' Seasons sorted by number, episodes sorted by number inside each (the source order is not trusted). Seasons without
' episodes are dropped. Stable for equal numbers.
function AnaloVod_groupSeasons(episodes as Object) as Object
    seasons = []
    for each e in episodes
        target = invalid
        for each s in seasons
            if s.number = e.seasonNumber then target = s
        end for
        if target = invalid then
            target = { number: e.seasonNumber, episodes: [] }
            seasons.Push(target)
        end if
        target.episodes.Push(e)
    end for
    AnaloVod_sortBy(seasons, "number")
    for each s in seasons
        AnaloVod_sortBy(s.episodes, "number")
    end for
    return seasons
end function

' In-place stable insertion sort on a numeric key (lists are small: seasons, episodes of one season).
sub AnaloVod_sortBy(list as Object, key as String)
    for i = 1 to list.Count() - 1
        cur = list[i]
        j = i - 1
        while j >= 0
            if list[j][key] <= cur[key] then exit while
            list[j + 1] = list[j]
            j = j - 1
        end while
        list[j + 1] = cur
    end for
end sub

function AnaloVod_findSeason(detail as Dynamic, number as Dynamic) as Dynamic
    if not Analo_Type_isMap(detail) then return invalid
    if not Analo_Type_isArray(detail.seasons) then return invalid
    for each s in detail.seasons
        if s.number = number then return s
    end for
    return invalid
end function

' Progress that says something: finished, or reached the minimum visible position (ProgressRules.MIN_VISIBLE_MS).
function AnaloVod_meaningful(p as Dynamic) as Boolean
    if not Analo_Type_isMap(p) then return false
    if p.status = "Completed" then return true
    if not Analo_Type_isNumber(p.maxPositionMs) then return false
    return p.maxPositionMs >= Analo_Progress_minVisibleMs()
end function

function AnaloVod_isCompleted(p as Dynamic) as Boolean
    if not Analo_Type_isMap(p) then return false
    return p.status = "Completed"
end function

' First episode after `currentId` (in order) that is not completed, or invalid when the series is finished.
function AnaloVod_nextEpisode(episodes as Object, currentId as String, progress as Object) as Dynamic
    at = AnaloVod_indexOfId(episodes, currentId)
    if at < 0 then return invalid
    for i = at + 1 to episodes.Count() - 1
        if not AnaloVod_isCompleted(progress[episodes[i].id]) then return episodes[i]
    end for
    return invalid
end function

' SeriesContinueWatching.pick: the single card of a series, or invalid.
'   in progress -> that episode with its progress; completed -> the next not-completed episode (its own in-progress
'   record reused); a hidden anchor hides the card; nothing meaningful -> invalid.
' Returns { episode, progress (or invalid), anchor (episode id), lastPlayedAt }.
' Ties on lastPlayedAt keep the earlier episode in series order (Kotlin keeps the first in map order).
function AnaloVod_continueCard(episodes as Object, progress as Object) as Dynamic
    latest = invalid
    latestEpisode = invalid
    for each e in episodes
        p = progress[e.id]
        if AnaloVod_meaningful(p) then
            if latest = invalid then
                latest = p
                latestEpisode = e
            else if p.lastPlayedAt > latest.lastPlayedAt then
                latest = p
                latestEpisode = e
            end if
        end if
    end for
    if latest = invalid then return invalid
    if latest.hidden = true then return invalid
    if latest.status = "InProgress" then
        return { episode: latestEpisode, progress: latest, anchor: latestEpisode.id, lastPlayedAt: latest.lastPlayedAt }
    end if
    nxt = AnaloVod_nextEpisode(episodes, latestEpisode.id, progress)
    if nxt = invalid then return invalid
    own = progress[nxt.id]
    if Analo_Type_isMap(own) then
        if own.status <> "InProgress" then own = invalid
    else
        own = invalid
    end if
    return { episode: nxt, progress: own, anchor: latestEpisode.id, lastPlayedAt: latest.lastPlayedAt }
end function

' Primary button of a series page (Android SeriesDetailScreen). codeFmt is the localized "series_episode_code" template.
' Returns { labelKey, args, episode, resumeMs (integer, 0 = from start), resume, hasCard, startOverKey, startOverArgs }.
function AnaloVod_seriesPrimary(episodes as Object, card as Dynamic, codeFmt as String) as Dynamic
    if episodes.Count() = 0 then return invalid
    target = episodes[0]
    prog = invalid
    if card <> invalid then
        target = card.episode
        prog = card.progress
    end if
    code = AnaloVod_episodeCode(target, codeFmt)
    decision = Analo_Progress_resumeDecision(prog, target.durationMs)
    r = { episode: target, resumeMs: 0, resume: false, hasCard: (card <> invalid), labelKey: "series_play_first", args: [code], startOverKey: "series_start_over", startOverArgs: [code], fraction: invalid }
    if decision.type = "Resume" then
        r.resume = true
        r.resumeMs = decision.positionMs
        r.labelKey = "series_resume"
        r.args = [code, AnaloVod_formatClock(decision.positionMs)]
        if Analo_Type_isNumber(target.durationMs) then
            if target.durationMs > 0 then r.fraction = AnaloVod_clamp01(decision.positionMs / target.durationMs)
        end if
    else if card <> invalid then
        r.labelKey = "series_play_next"
    end if
    return r
end function

function AnaloVod_episodeCode(episode as Object, codeFmt as String) as String
    return AnaloVod_fmt(codeFmt, [episode.seasonNumber, episode.number])
end function

' Season the page opens on: the card's episode season, else the first season.
function AnaloVod_defaultSeason(seasons as Object, card as Dynamic) as Dynamic
    if seasons.Count() = 0 then return invalid
    if card <> invalid then
        for each s in seasons
            if s.number = card.episode.seasonNumber then return s.number
        end for
    end if
    return seasons[0].number
end function

' Per-episode status (Android episodeLine): "watched", "progress" (position > 0) or "none".
function AnaloVod_episodeStatus(progress as Dynamic) as Object
    if AnaloVod_isCompleted(progress) then return { kind: "watched", positionMs: 0 }
    if Analo_Type_isMap(progress) then
        if Analo_Type_isNumber(progress.positionMs) then
            if progress.positionMs > 0 then return { kind: "progress", positionMs: progress.positionMs }
        end if
    end if
    return { kind: "none", positionMs: 0 }
end function

' Episode row text: "E<n> · title · duration · status" skipping what is missing. Templates come from the locale.
function AnaloVod_episodeLine(episode as Object, progress as Dynamic, shortFmt as String, watchedText as String, progressFmt as String) as String
    parts = [AnaloVod_fmt(shortFmt, [episode.number]), AnaloVod_str(episode.title)]
    if Analo_Type_isNumber(episode.durationMs) then parts.Push(AnaloVod_formatClock(episode.durationMs))
    st = AnaloVod_episodeStatus(progress)
    if st.kind = "watched" then
        parts.Push(watchedText)
    else if st.kind = "progress" then
        parts.Push(AnaloVod_fmt(progressFmt, [AnaloVod_formatClock(st.positionMs)]))
    end if
    return AnaloVod_join(parts, " " + Chr(183) + " ")
end function
