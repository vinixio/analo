' SceneGraph smoke for the live components in brs-node. Proves they load, expose their contract and react to keys.
' Does not prove layout, rendering, focus feel, timers or playback on a real Roku.

function SCh(id as string, number as dynamic, name as string) as object
    return { id: id, number: number, name: name, logo: invalid, epgId: invalid }
end function

sub Main()
    t = LiveTest_new()
    t.begin("smoke")

    d = CreateObject("roSGNode", "LiveExitDialog")
    t.ok(d <> invalid, "LiveExitDialog is created")
    d.open = true
    t.eq("Exit ANALO?", d.findNode("title").text, "dialog shows the localized title")
    t.eq("Exit", d.findNode("confirm").text, "dialog confirm label")
    t.eq("Cancel", d.findNode("cancel").text, "dialog cancel label")

    q = CreateObject("roSGNode", "LiveQuickMenu")
    t.ok(q <> invalid, "LiveQuickMenu is created")
    q.showSettings = true
    q.favoriteState = "add"
    q.profileName = "Ana"
    q.open = true
    t.eq(5, q.findNode("row1").getChildCount(), "menu row 1: Movies, Series, Guide, Live TV, Settings")
    t.eq(3, q.findNode("row2").getChildCount(), "menu row 2: favorite, dial, profiles")
    t.eq("Live TV", q.findNode("row1").getChild(3).text, "Live TV is in the bar")
    q.showSettings = false
    q.favoriteState = "none"
    q.open = false
    q.open = true
    t.eq(4, q.findNode("row1").getChildCount(), "Settings is hidden for non-administrators")
    t.eq(2, q.findNode("row2").getChildCount(), "no favorite button without a channel")

    s = CreateObject("roSGNode", "LiveScreen")
    t.ok(s <> invalid, "LiveScreen is created")
    s.profileId = "p1"
    s.categories = [{ id: "news", name: "News", channels: [SCh("a", 7, "Alpha"), SCh("b", 70, "Bravo")] }, { id: "kids", name: "Kids", channels: [SCh("c", 12, "Cartoon")] }]
    t.eq(false, s.findNode("emptyState").visible, "empty state is hidden with channels")
    t.eq(false, s.findNode("info").visible, "full-screen video: no overlay at start")
    handled = SmokeKey(s, "down")
    t.eq(true, s.findNode("info").visible, "down shows the channel banner")
    t.eq("Bravo", s.findNode("infoName").text, "banner shows the channel name")
    t.eq("70", s.findNode("infoNumber").text, "banner shows the channel number")
    t.eq("News", s.findNode("infoCategory").text, "banner shows the category")
    t.eq("Press * for the menu", s.findNode("infoHint").text, "banner shows the menu hint")
    handled = SmokeKey(s, "right")
    t.eq(true, s.findNode("categoryBanner").visible, "right shows the category banner")
    t.eq("Kids", s.findNode("categoryName").text, "category banner names the category")
    t.eq("2 / 2", s.findNode("categoryPosition").text, "category banner shows the position")
    handled = SmokeKey(s, "back")
    t.eq(true, s.findNode("exitDialog").visible, "BACK shows the exit dialog")
    t.eq(false, s.findNode("menu").visible, "BACK does not open the menu")
    handled = SmokeKey(s, "back")
    t.eq(false, s.findNode("exitDialog").visible, "BACK on the dialog dismisses it")
    handled = SmokeKey(s, "options")
    t.eq(true, s.findNode("menu").visible, "options (*) opens the quick menu")
    handled = SmokeKey(s, "back")
    t.eq(false, s.findNode("menu").visible, "BACK closes the quick menu")

    e = CreateObject("roSGNode", "LiveScreen")
    e.isAdministrator = true
    e.categories = []
    t.eq(true, e.findNode("emptyState").visible, "empty catalog shows the empty state")
    t.eq("No channels available", e.findNode("emptyTitle").text, "empty title")
    n = CreateObject("roSGNode", "LiveScreen")
    n.categories = []
    t.eq("Nothing is available in this profile yet. Ask an administrator.", n.findNode("emptyTitle").text, "non-administrators see a neutral message")
    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

' Delivers a key press through the screen's public handleKey function.
function SmokeKey(screen as object, key as string) as boolean
    return screen.callFunc("handleKey", key)
end function
