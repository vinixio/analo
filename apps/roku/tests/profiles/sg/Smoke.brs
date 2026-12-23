' SceneGraph smoke test for stream S7a on the staged build. Structure only: no focus, key or rendering behavior is proven.
sub Main()
    passed = 0
    failed = 0
    checks = []
    p = CreateObject("roSGNode", "ProfilePicker")
    checks.Push({ ok: p <> invalid, msg: "ProfilePicker is created" })
    p.profiles = [
        { id: "a", name: "Mom", role: "Administrator", avatar: 1, startScreen: "Live" }
        { id: "b", name: "Kid", role: "Child", avatar: 2, startScreen: "Movies" }
    ]
    p.activeId = "b"
    tiles = p.findNode("tiles")
    checks.Push({ ok: tiles.getChildCount() = 2, msg: "picker draws one tile per profile" })
    p.managing = true
    checks.Push({ ok: tiles.getChildCount() = 3, msg: "managing adds the Add tile" })
    checks.Push({ ok: p.blockBack = true, msg: "picker blocks BACK by default" })
    checks.Push({ ok: p.findNode("title").text = "Who's watching?", msg: "picker title is localized" })

    ' Ports with function-valued fields.
    pad = CreateObject("roSGNode", "PinPad")
    checks.Push({ ok: pad <> invalid, msg: "PinPad is created" })
    checks.Push({ ok: pad.findNode("keys").getChildCount() = 12, msg: "pad has twelve keys" })
    pad.mode = "create"
    pad.begin = true
    checks.Push({ ok: pad.findNode("title").text = "Choose a PIN (4 to 8 digits)", msg: "create mode asks for a new PIN" })

    gate = CreateObject("roSGNode", "AdminGate")
    checks.Push({ ok: gate <> invalid, msg: "AdminGate is created" })
    gate.request = "parental"
    checks.Push({ ok: gate.findNode("pad").visible = false, msg: "gate does not show the pad when no PIN is set" })

    pm = CreateObject("roSGNode", "ProfileManager")
    pm.activeId = "a"
    pm.begin = true
    checks.Push({ ok: pm.findNode("menu").getChildCount() > 0, msg: "manager opens its list (no PIN set)" })
    checks.Push({ ok: pm <> invalid, msg: "ProfileManager is created" })

    for each c in checks
        if c.ok
            passed = passed + 1
            print "PASS smoke :: " + c.msg
        else
            failed = failed + 1
            print "FAIL smoke :: " + c.msg
        end if
    end for
    print "RESULT passed=" + passed.ToStr() + " failed=" + failed.ToStr()
end sub
