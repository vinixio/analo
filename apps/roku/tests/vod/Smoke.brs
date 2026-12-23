' SceneGraph smoke test of the VOD components in brs-node. It proves the components load and react to their fields;
' it does not prove layout, focus speed, memory or anything on a real Roku.

sub Main()
    t = VodTest_new()
    t.begin("smoke")
    cats = [
        { id: "c1", name: "Drama", items: [{ id: "xt:vod:1", title: "Film", year: 2001, artwork: "http://x/p.jpg", durationMs: 6000000 }, { id: "xt:vod:2", title: "No art", year: invalid, artwork: invalid, durationMs: invalid }] },
        { id: "c2", name: "Empty", items: [] },
        { id: "c3", name: "Comedy", items: [{ id: "xt:vod:3", title: "Laugh", year: 2010, artwork: invalid, durationMs: invalid }] }
    ]
    b = CreateObject("roSGNode", "VodBrowseScreen")
    t.ok(b <> invalid, "VodBrowseScreen is created")
    b.kind = "movies"
    b.profile = { id: "p1", name: "Ana", role: "Administrator" }
    b.categories = cats
    t.eq("Movies", b.findNode("title").text, "movies title is localized")
    tabs = b.findNode("tabs").findNode("items")
    t.eq(2, tabs.getChildCount(), "one tab per non-empty category")
    t.eq(2, b.findNode("grid").content.getChildCount(), "grid holds the first category")
    t.eq("Film (2001)", b.findNode("grid").content.getChild(0).title, "label has the year")
    b.findNode("tabs").selectedIndex = 1
    t.eq(1, b.findNode("grid").content.getChildCount(), "selecting a tab swaps the grid content")
    b.categories = []
    t.eq(true, b.findNode("empty").visible, "empty state is shown without categories")
    t.eq("No movies available in this profile.", b.findNode("empty").text, "empty text")
    b.kind = "series"
    t.eq("Series", b.findNode("title").text, "series title")

    it = CreateObject("roSGNode", "VodPosterItem")
    t.ok(it <> invalid, "VodPosterItem is created")
    vt = CreateObject("roSGNode", "VodTab")
    vt.text = "Drama"
    t.ok(vt.measuredSize[0] >= 96, "VodTab reports a size")

    d = CreateObject("roSGNode", "VodDetailScreen")
    t.ok(d <> invalid, "VodDetailScreen is created")
    d.kind = "movies"
    d.profile = { id: "p1" }
    d.item = cats[0].items[0]
    t.eq("loading", d.loadState, "without ports the screen waits for the host")
    t.eq("Play", d.findNode("actions").getChild(0).text, "a movie is playable while metadata loads")
    d.detail = { info: { plot: "A plot.", genre: "Drama", releaseDate: "2001-02-03", rating: 7.5 }, seasons: [] }
    d.progressMap = { "xt:vod:1": { positionMs: 1800000, maxPositionMs: 1800000, durationMs: 6000000, status: "InProgress", lastPlayedAt: 5, hidden: false } }
    t.eq("loaded", d.loadState, "detail from the host loads")
    t.eq("Film", d.findNode("title").text, "detail title")
    t.eq("A plot.", d.findNode("plot").text, "synopsis")
    acts = d.findNode("actions")
    t.eq(3, acts.getChildCount(), "resume, favorite and start over")
    t.eq("Resume from 30:00", acts.getChild(0).text, "resume label")
    t.eq("Add to favorites", acts.getChild(1).text, "favorite label")
    t.eq("30 of 100 min", d.findNode("progressText").text, "progress text")
    d.isFavorite = true
    t.eq("Remove from favorites", d.findNode("actions").getChild(1).text, "favorite state from the host")

    s = CreateObject("roSGNode", "VodDetailScreen")
    s.kind = "series"
    s.item = { id: "xt:series:1", title: "Harbor Tales", year: 2020, artwork: invalid }
    t.eq("Back to series", s.findNode("actions").getChild(0).text, "loading state offers Back")
    s.detail = { info: {}, seasons: [{ number: 2, episodes: [{ id: "xt:episode:21", seriesId: "xt:series:1", seasonNumber: 2, number: 1, title: "Two", durationMs: 2400000 }] }, { number: 1, episodes: [{ id: "xt:episode:11", seriesId: "xt:series:1", seasonNumber: 1, number: 1, title: "One", durationMs: 2400000 }] }] }
    s.progressMap = { "xt:episode:11": { positionMs: 0, maxPositionMs: 0, durationMs: 2400000, status: "Completed", lastPlayedAt: 5, hidden: false } }
    t.eq("loaded", s.loadState, "series detail loads")
    t.eq("Play next: S2 " + Chr(183) + " E1", s.findNode("actions").getChild(0).text, "next episode after a completed one")
    t.eq(2, s.findNode("seasons").getChildCount(), "one button per season")
    t.eq("Season 1", s.findNode("seasons").getChild(0).text, "seasons are sorted")
    t.eq(1, s.findNode("episodes").content.getChildCount(), "episodes of the card's season")

    f = CreateObject("roSGNode", "VodDetailScreen")
    f.kind = "series"
    f.item = { id: "xt:series:9", title: "Broken" }
    f.loadState = "error"
    t.eq("Try again", f.findNode("actions").getChild(0).text, "a failed load offers retry")
    t.eq("The episodes could not be loaded. Check your connection and try again.", f.findNode("message").text, "error message")

    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub
