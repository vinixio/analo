' SceneGraph smoke test for the source screens in brs-node. It proves the components load, expose their contract and
' route the port fields. It does not prove layout, the firmware keyboard or dialogs, or anything on a real Roku.

sub Main()
    t = SrcTest_new()
    t.begin("noSource")
    n = CreateObject("roSGNode", "NoSourceScreen")
    t.ok(n <> invalid, "NoSourceScreen is created")
    n.isAdministrator = true
    t.eq("No IPTV source yet", n.findNode("title").text, "admin sees the Android title")
    t.eq("Add your Xtream Codes account or M3U list in Settings to start watching.", n.findNode("body").text, "admin sees the body")
    t.eq("Open Settings", n.findNode("open").text, "admin sees Open Settings")
    t.eq(true, n.findNode("open").visible, "the button is visible for an admin")
    n.findNode("open").activated = true
    t.eq(true, n.openSettings, "OK on the button raises openSettings")
    n2 = CreateObject("roSGNode", "NoSourceScreen")
    t.eq("Nothing is available in this profile yet. Ask an administrator.", n2.findNode("title").text, "non-admin sees the neutral message")
    t.eq("", n2.findNode("body").text, "non-admin sees no body")
    t.eq(false, n2.findNode("open").visible, "non-admin has no button")
    n2.findNode("open").activated = true
    t.eq(false, n2.openSettings, "a hidden button cannot open Settings for a non-admin")

    t.begin("form")
    f = CreateObject("roSGNode", "SourceForm")
    t.ok(f <> invalid, "SourceForm is created")
    rows = f.findNode("rows")
    t.eq(7, rows.getChildCount(), "Xtream shows seven rows")
    f.entry = { field: "server", value: "http://user:pw@host.example:8080/" }
    f.entry = { field: "username", value: "alice" }
    f.entry = { field: "password", value: "hunter2" }
    all = ""
    for i = 0 to rows.getChildCount() - 1
        all = all + "|" + rows.getChild(i).text
    end for
    t.ok(Instr(1, all, "http://host.example:8080") > 0, "the host is shown")
    t.ok(Instr(1, all, "hunter2") = 0 and Instr(1, all, "alice") = 0 and Instr(1, all, "pw") = 0, "no secret appears on screen")
    f.findNode("test").activated = true
    t.ok(f.testRequest <> invalid, "Test connection raises testRequest")
    t.eq("http://user:pw@host.example:8080", f.testRequest.config.server, "the request carries the normalized server")
    t.eq(true, f.busy, "busy while testing")
    f.testResult = { ok: false, error: "unauthorized" }
    t.eq(false, f.busy, "not busy after the result")
    t.eq("The server rejected the credentials.", f.findNode("status").text, "the error text is the Android one")
    f.saveResult = { ok: true, channelCount: 3 }
    t.eq(true, f.sourceSaved, "a successful save raises sourceSaved")
    all = ""
    for i = 0 to rows.getChildCount() - 1
        all = all + "|" + rows.getChild(i).text
    end for
    t.ok(Instr(1, all, "Not set") > 0 and Instr(1, all, "Entered") = 0, "secrets are cleared after the save")
    f.entry = { field: "type", value: "m3u" }
    t.eq(5, rows.getChildCount(), "M3U shows five rows")
    g = CreateObject("roSGNode", "SourceForm")
    g.findNode("save").activated = true
    t.eq(invalid, g.saveRequest, "an empty form never reaches the save port")
    t.ok(Instr(1, g.findNode("status").text, "http or https") > 0, "validation errors are shown")

    t.begin("settings")
    s = CreateObject("roSGNode", "SettingsScreen")
    t.ok(s <> invalid, "SettingsScreen is created")
    s.isAdministrator = true
    s.versionText = "0.1.0"
    s.current = { type: "xtream", host: "http://host.example:8080" }
    sr = s.findNode("rows")
    t.eq(4, sr.getChildCount(), "source, remove, language and back")
    t.eq("Version 0.1.0", Mid(s.findNode("info").text, Len("About: ") + 1), "about shows the version")
    s.findNode("source").activated = true
    t.ok(s.gateRequest <> invalid, "editing the source asks the gate")
    t.eq(false, s.editSourceRequested, "nothing happens before the gate answers")
    s.gateResult = { id: "stale", granted: true }
    t.eq(false, s.editSourceRequested, "a stale answer does nothing")
    s.findNode("source").activated = true
    s.gateResult = { id: s.gateRequest.id, granted: false }
    t.eq(false, s.editSourceRequested, "a denial does nothing")
    s.findNode("source").activated = true
    s.gateResult = { id: s.gateRequest.id, granted: true }
    t.eq(true, s.editSourceRequested, "a granted answer opens the source form")
    s.findNode("language").activated = true
    t.eq("es", s.languageRequested.language, "language toggles to Spanish")
    s.language = "es"
    s.findNode("language").activated = true
    t.eq("en", s.languageRequested.language, "and back to English")
    s2 = CreateObject("roSGNode", "SettingsScreen")
    t.eq(1, s2.findNode("rows").getChildCount(), "a non-admin only gets Back")
    s2.findNode("back").activated = true
    t.eq(true, s2.backRequested, "Back raises backRequested")

    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub
