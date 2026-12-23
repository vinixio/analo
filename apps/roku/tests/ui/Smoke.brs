' SceneGraph smoke test: components load and expose their contract in brs-node. It does not prove layout or
' rendering (brs-node measures Label heights as 0 when a font is declared) and says nothing about a real Roku.

sub Main()
    t = UiTest_new()
    t.begin("smoke")

    b = CreateObject("roSGNode", "AnaloButton")
    t.ok(b <> invalid, "AnaloButton is created")
    b.text = "Retry"
    t.eq(true, b.measuredSize[0] >= 240 and b.measuredSize[1] >= 88, "button reports at least its minimum size")
    b.variant = "primary"
    b.active = true
    t.ok(b.measuredSize[0] > 0, "button relayouts after variant and active change")

    tb = CreateObject("roSGNode", "TopBar")
    t.ok(tb <> invalid, "TopBar is created")
    tb.wordmarkText = "analo."
    tb.destinations = [{ id: "live", text: "Live TV" }, { id: "guide", text: "Guide" }, { id: "settings", text: "Settings" }]
    tb.activeId = "guide"
    items = tb.findNode("items")
    t.eq(3, items.getChildCount(), "TopBar builds one button per destination")
    t.eq("analo.", tb.findNode("wordmark").text, "TopBar shows the wordmark")
    t.eq(true, items.getChild(1).active, "the active destination is marked")
    t.eq(false, items.getChild(0).active, "other destinations are not marked")
    tb.destinations = [{ id: "live", text: "Live TV" }]
    t.eq(1, items.getChildCount(), "TopBar rebuilds when destinations change")

    w = CreateObject("roSGNode", "WelcomeScreen")
    t.ok(w <> invalid, "WelcomeScreen is created")
    t.eq("analo.", w.findNode("wordmark").text, "welcome shows the wordmark")
    t.eq("From yesterday to today.", w.findNode("tagline").text, "welcome shows the localized tagline (device locale en_US)")
    t.eq("center", w.findNode("wordmark").horizAlign, "wordmark is centered with horizAlign")
    t.eq("center", w.findNode("tagline").horizAlign, "tagline is centered with horizAlign")
    t.eq(1728, w.findNode("wordmark").width, "wordmark spans the safe width")
    t.eq(0, w.findNode("wordmark").height, "wordmark height is not fixed (grows with the text)")
    t.eq(false, w.done, "welcome is not done at creation")

    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub
