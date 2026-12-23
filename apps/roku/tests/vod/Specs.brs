' Pure-logic specs for source/vod. Cases are copied from core/domain SeriesProgressTest.kt, DetailScreen.kt decisions and
' Format.kt. They prove the logic under brs-node, not behavior on a Roku.

function VodSpec_ep(id as Integer, season as Integer, n as Integer) as Object
    return { id: "xt:episode:" + Str(id).Trim(), seriesId: "xt:series:1", seasonNumber: season, number: n, title: "E" + Str(id).Trim(), durationMs: 2400000 }
end function

function VodSpec_rec(status as String, at as Integer, pos as Integer, hidden as Boolean) as Object
    return { positionMs: pos, maxPositionMs: pos, durationMs: 2400000, status: status, lastPlayedAt: at, hidden: hidden }
end function

function VodSpec_eps() as Object
    return [VodSpec_ep(11, 1, 1), VodSpec_ep(12, 1, 2), VodSpec_ep(21, 2, 1)]
end function

' pick(records...) where each arg is { id, rec }.
function VodSpec_pick(list as Object) as Dynamic
    p = {}
    for each r in list
        p["xt:episode:" + Str(r.id).Trim()] = r.rec
    end for
    return AnaloVod_continueCard(VodSpec_eps(), p)
end function

function VodSpec_r(id as Integer, status as String, at as Integer, pos = 0 as Integer, hidden = false as Boolean) as Object
    return { id: id, rec: VodSpec_rec(status, at, pos, hidden) }
end function

sub Main()
    t = VodTest_new()
    specFormat(t)
    specContinueCard(t)
    specPrimary(t)
    specMovie(t)
    specGrouping(t)
    specEpisodeLine(t)
    specBrowse(t)
    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

sub specFormat(t as Object)
    t.begin("format")
    t.eq("0:00", AnaloVod_formatClock(0), "zero")
    t.eq("0:00", AnaloVod_formatClock(-5), "negative is zero")
    t.eq("1:05", AnaloVod_formatClock(65000), "m:ss")
    t.eq("40:00", AnaloVod_formatClock(2400000), "40 minutes")
    t.eq("1:01:01", AnaloVod_formatClock(3661000), "h:mm:ss")
    t.eq("0:00", AnaloVod_formatClock(invalid), "invalid is zero")
    t.eq("7.5", AnaloVod_ratingText(7.5), "rating 7.5")
    t.eq("8.0", AnaloVod_ratingText(8), "rating 8")
    t.eq(invalid, AnaloVod_ratingText(invalid), "no rating")
    t.eq(2019, AnaloVod_yearFromDate("2019-05-02"), "year from release date")
    t.eq(invalid, AnaloVod_yearFromDate("n/a"), "bad release date")
    t.eq(invalid, AnaloVod_yearFromDate("20"), "short release date")
    t.eq(invalid, AnaloVod_detailMeta(invalid, invalid, invalid), "empty meta is invalid")
    dot = " " + Chr(183) + " "
    t.eq("1999" + dot + "1:30:00" + dot + Chr(9733) + " 7.5", AnaloVod_detailMeta(1999, 5400000, 7.5), "meta joins year, duration, rating")
    t.eq("1999", AnaloVod_detailMeta(1999, invalid, invalid), "meta skips missing parts")
    t.eq("Resume from 1:05", AnaloVod_fmt("Resume from %1$s", ["1:05"]), "fmt %s")
    t.eq("5 of 40 min", AnaloVod_fmt("%1$d of %2$d min", [5, 40]), "fmt %d twice")
    t.eq("Harbor (2020)", AnaloVod_itemLabel({ title: "Harbor", year: 2020 }), "label with year")
    t.eq("Harbor", AnaloVod_itemLabel({ title: "Harbor", year: invalid }), "label without year")
end sub

sub specContinueCard(t as Object)
    t.begin("continue")
    t.eq(invalid, VodSpec_pick([]), "no progress gives no card")
    c = VodSpec_pick([VodSpec_r(12, "InProgress", 10, 120000)])
    t.eq("xt:episode:12", c.episode.id, "in progress episode is the card")
    t.eq(120000, c.progress.positionMs, "card keeps its progress")
    t.eq(invalid, VodSpec_pick([VodSpec_r(11, "InProgress", 10, 5000)]), "barely started episode is ignored")
    a = VodSpec_pick([VodSpec_r(11, "Completed", 10)])
    t.eq("xt:episode:12", a.episode.id, "completed advances to the next episode")
    t.eq(invalid, a.progress, "next episode has no progress")
    b = VodSpec_pick([VodSpec_r(11, "Completed", 5), VodSpec_r(12, "Completed", 10)])
    t.eq("xt:episode:21", b.episode.id, "completed advances across seasons")
    t.eq(invalid, VodSpec_pick([VodSpec_r(11, "Completed", 1), VodSpec_r(12, "Completed", 2), VodSpec_r(21, "Completed", 3)]), "finished series has no card")
    d = VodSpec_pick([VodSpec_r(21, "InProgress", 5, 60000), VodSpec_r(11, "Completed", 9)])
    t.eq("xt:episode:12", d.episode.id, "most recent episode wins over an older one in progress")
    e = VodSpec_pick([VodSpec_r(11, "Completed", 10), VodSpec_r(12, "InProgress", 3, 90000)])
    t.eq("xt:episode:12", e.episode.id, "next episode reuses its own progress")
    t.eq(90000, e.progress.positionMs, "reused progress position")
    t.eq(invalid, VodSpec_pick([VodSpec_r(11, "Completed", 10, 0, true)]), "hidden anchor hides the card")
    h = VodSpec_pick([VodSpec_r(11, "Completed", 10, 0, true), VodSpec_r(12, "Completed", 11)])
    t.eq("xt:episode:21", h.episode.id, "something newer replaces the hidden anchor")
    u = VodSpec_pick([VodSpec_r(11, "Completed", 5), VodSpec_r(12, "InProgress", 9, 0)])
    t.eq("xt:episode:12", u.episode.id, "marking unwatched does not erase an earlier completed episode card")
    eps = VodSpec_eps()
    t.eq("xt:episode:21", AnaloVod_nextEpisode(eps, "xt:episode:12", {}).id, "nextEpisode crosses seasons")
    t.eq(invalid, AnaloVod_nextEpisode(eps, "xt:episode:21", {}), "nextEpisode after the last is invalid")
    t.eq(invalid, AnaloVod_nextEpisode(eps, "xt:episode:99", {}), "nextEpisode of an unknown id is invalid")
end sub

sub specPrimary(t as Object)
    t.begin("primary")
    fmt = "S%1$d " + Chr(183) + " E%2$d"
    eps = VodSpec_eps()
    p = AnaloVod_seriesPrimary(eps, invalid, fmt)
    t.eq("series_play_first", p.labelKey, "no card: play first")
    t.eq("xt:episode:11", p.episode.id, "first episode is the target")
    t.eq(0, p.resumeMs, "starts from zero")
    c = AnaloVod_continueCard(eps, { "xt:episode:11": VodSpec_rec("Completed", 10, 0, false) })
    n = AnaloVod_seriesPrimary(eps, c, fmt)
    t.eq("series_play_next", n.labelKey, "completed card: play next")
    t.eq(false, n.resume, "next is not a resume")
    r = AnaloVod_continueCard(eps, { "xt:episode:12": VodSpec_rec("InProgress", 10, 120000, false) })
    s = AnaloVod_seriesPrimary(eps, r, fmt)
    t.eq("series_resume", s.labelKey, "in progress: resume")
    t.eq(120000, s.resumeMs, "resume position")
    t.eq("2:00", s.args[1], "resume clock")
    t.eq("S1 " + Chr(183) + " E2", s.args[0], "episode code")
    t.ok(s.fraction > 0.049 and s.fraction < 0.051, "progress fraction is 120000/2400000")
    t.eq(invalid, AnaloVod_seriesPrimary([], invalid, fmt), "no episodes: no primary")
    t.eq(1, AnaloVod_defaultSeason(AnaloVod_groupSeasons(eps), invalid), "default season is the first")
    t.eq(2, AnaloVod_defaultSeason(AnaloVod_groupSeasons(eps), AnaloVod_continueCard(eps, { "xt:episode:21": VodSpec_rec("InProgress", 3, 60000, false) })), "default season follows the card")
end sub

sub specMovie(t as Object)
    t.begin("movie")
    movie = { id: "xt:vod:1", title: "Film", durationMs: 6000000, year: 2001 }
    a = AnaloVod_movieAction(movie, {}, invalid)
    t.eq(false, a.resume, "no progress: Play")
    prog = { positionMs: 1800000, maxPositionMs: 1800000, durationMs: 6000000, status: "InProgress", hidden: false }
    b = AnaloVod_movieAction(movie, {}, prog)
    t.eq(true, b.resume, "30 min in: Resume")
    t.eq(1800000, b.positionMs, "resume position")
    t.eq("detail_progress_min", b.progressKey, "minutes text when the duration is known")
    t.eq([30, 100], b.progressArgs, "30 of 100 min")
    t.ok(b.fraction > 0.29 and b.fraction < 0.31, "fraction 0.3")
    c = AnaloVod_movieAction({ id: "xt:vod:2", title: "X", durationMs: invalid }, {}, prog)
    t.eq("detail_progress_only", c.progressKey, "clock-only text without a duration")
    d = AnaloVod_movieAction({ id: "xt:vod:2", title: "X", durationMs: invalid }, { durationMs: 6000000 }, prog)
    t.eq(6000000, d.durationMs, "info duration is shown when the movie has none")
    done = { positionMs: 5900000, maxPositionMs: 5900000, durationMs: 6000000, status: "Completed", hidden: false }
    e = AnaloVod_movieAction(movie, {}, done)
    t.eq(false, e.resume, "completed starts over")
    t.eq(true, e.watched, "completed is watched")
    f = AnaloVod_movieAction(movie, {}, { positionMs: 5000, maxPositionMs: 5000, durationMs: 6000000, status: "InProgress", hidden: false })
    t.eq(false, f.resume, "under 15 s starts over")
    t.eq(2001, AnaloVod_detailYear(movie, { releaseDate: "1990-01-01" }), "item year wins")
    t.eq(1990, AnaloVod_detailYear({ id: "x", title: "y" }, { releaseDate: "1990-01-01" }), "release date year as fallback")
end sub

sub specGrouping(t as Object)
    t.begin("grouping")
    shuffled = [VodSpec_ep(21, 2, 1), VodSpec_ep(12, 1, 2), VodSpec_ep(11, 1, 1)]
    g = AnaloVod_groupSeasons(shuffled)
    t.eq(2, g.Count(), "two seasons")
    t.eq(1, g[0].number, "seasons sorted")
    t.eq("xt:episode:11", g[0].episodes[0].id, "episodes sorted")
    t.eq("xt:episode:12", g[0].episodes[1].id, "second episode")
    t.eq(1, AnaloVod_groupSeasons([VodSpec_ep(5, 3, 1)]).Count(), "single season")
    t.eq(0, AnaloVod_groupSeasons([]).Count(), "no episodes, no seasons")
    t.eq(3, AnaloVod_episodes({ seasons: g }).Count(), "episodes flatten in order")
    t.eq(invalid, AnaloVod_findSeason({ seasons: g }, 9), "unknown season")
end sub

sub specEpisodeLine(t as Object)
    t.begin("episodeLine")
    dot = " " + Chr(183) + " "
    e = VodSpec_ep(12, 1, 2)
    t.eq("E2" + dot + "E12" + dot + "40:00", AnaloVod_episodeLine(e, invalid, "E%1$d", "Watched", "%1$s watched"), "plain line")
    t.eq("E2" + dot + "E12" + dot + "40:00" + dot + "Watched", AnaloVod_episodeLine(e, VodSpec_rec("Completed", 1, 0, false), "E%1$d", "Watched", "%1$s watched"), "watched line")
    t.eq("E2" + dot + "E12" + dot + "40:00" + dot + "2:00 watched", AnaloVod_episodeLine(e, VodSpec_rec("InProgress", 1, 120000, false), "E%1$d", "Watched", "%1$s watched"), "in progress line")
    t.eq("progress", AnaloVod_episodeStatus(VodSpec_rec("InProgress", 1, 1000, false)).kind, "any position is progress")
    t.eq("none", AnaloVod_episodeStatus(VodSpec_rec("InProgress", 1, 0, false)).kind, "zero position is none")
end sub

sub specBrowse(t as Object)
    t.begin("browse")
    cats = [{ id: "a", name: "A", items: [{ id: "1" }, { id: "2" }, { id: "3" }] }, { id: "b", name: "Empty", items: [] }, { id: "c", name: "C", items: [{ id: "4" }] }]
    v = AnaloVod_visibleCategories(cats)
    t.eq(2, v.Count(), "empty categories are dropped")
    t.eq("c", v[1].id, "order is kept")
    t.eq(0, AnaloVod_visibleCategories(invalid).Count(), "invalid categories")
    p = AnaloVod_pageItems(v[0], 2)
    t.eq(2, p.items.Count(), "page is capped")
    t.eq(3, p.total, "total is reported")
    t.eq(true, p.truncated, "truncated flag")
    q = AnaloVod_pageItems(v[0], 10)
    t.eq(false, q.truncated, "not truncated under the cap")
    loc = AnaloVod_locateItem(v, "4")
    t.eq(1, loc.categoryIndex, "locate across categories")
    t.eq(0, loc.itemIndex, "locate index")
    t.eq(invalid, AnaloVod_locateItem(v, "zzz"), "locate unknown")
end sub
