' SceneGraph smoke test for HomeScreen on the staged build. Proves the component loads, builds shelves from the
' interface fields and emits its signals in brs-node. It does not prove layout, focus feel or image loading on a Roku.

sub Main()
    t = AnaloTest_new()
    t.begin("smoke")
    home = CreateObject("roSGNode", "HomeScreen")
    t.ok(home <> invalid, "HomeScreen is created")
    if home = invalid
        print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
        return
    end if

    home.profile = { id: "p1", role: "Administrator", startScreen: "Live" }
    home.policy = { allowed: [], denied: [] }
    home.catalog = [
        { id: "xt:vod:1", kind: "movie", title: "One", posterUrl: "http://img/1", durationMs: 600000 }
        { id: "xt:vod:2", kind: "movie", title: "Two", posterUrl: "http://img/2", durationMs: 600000 }
        { id: "xt:live:5", kind: "live", title: "News", posterUrl: "http://img/5" }
    ]
    home.progress = [
        { contentId: "xt:vod:1", positionMs: 150000, maxPositionMs: 150000, durationMs: 600000, status: "InProgress", hidden: false, lastPlayedAt: 100 }
        { contentId: "xt:vod:2", positionMs: 300000, maxPositionMs: 300000, durationMs: 600000, status: "InProgress", hidden: false, lastPlayedAt: 200 }
    ]
    home.favorites = []
    home.callFunc("refreshNow")

    strip = home.findNode("continue_strip")
    t.eq(2, strip.getChildCount(), "Continue watching builds one card per record")
    t.eq("Two", strip.getChild(0).card.title, "most recent record is first")
    t.eq(50, strip.getChild(0).card.percent, "card carries the progress percent")
    t.eq("Continue watching", home.findNode("continue_title").text, "shelf title uses the Android string")
    t.eq(true, home.findNode("favorites_empty").visible, "empty Favorites shows plain text")
    t.eq(false, home.findNode("favorites_clip").visible, "empty Favorites shows no cards")
    t.ok(home.findNode("favorites_empty").text <> "home_favorites_empty", "empty text is localized, not the key")
    t.eq(3, home.findNode("topBar").findNode("items").getChildCount(), "top bar offers Live, Movies and Series")

    home.favorites = ["xt:live:5", "xt:vod:404"]
    home.callFunc("refreshNow")
    t.eq(1, home.findNode("favorites_strip").getChildCount(), "Favorites builds cards for known, authorized ids")
    t.eq(false, home.findNode("favorites_empty").visible, "Favorites empty text hides once there are cards")

    home.active = true
    t.eq(true, home.callFunc("handleKey", "OK"), "OK is handled on a card")
    t.eq("xt:vod:2", home.playRequested.item.id, "OK requests playback of the focused item")
    t.eq(300000, home.playRequested.resumeMs, "playback request carries the resume position")
    t.eq(true, home.callFunc("handleKey", "options"), "OPTIONS is handled")
    t.eq("xt:vod:2", home.removeRequested, "OPTIONS requests removal of the focused Continue watching card")
    t.eq(1, home.findNode("continue_strip").getChildCount(), "the removed card leaves the shelf at once")
    t.eq(false, home.callFunc("handleKey", "back"), "BACK bubbles to the app")

    home.findNode("topBar").selectedId = "movies"
    t.eq("movies", home.navigate, "choosing Movies in the top bar signals navigate")

    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

