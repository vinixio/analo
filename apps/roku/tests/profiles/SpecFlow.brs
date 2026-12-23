sub SpecPinFlow(t as object)
    t.begin("pin-flow")
    clk = { now: 1000000& }
    ports = ProfTest_ports(clk)
    sec = Analo_AdminSecurity_create(ports)
    enter = sub(flow as object, digits as string)
        for i = 1 to Len(digits)
            flow.digit(Mid(digits, i, 1))
        end for
        flow.submit()
    end sub
    ' create: new, then confirm
    f = Analo_PinFlow_create("create", sec)
    t.eq("pin_title_new", f.view().titleKey, "create starts at the new-PIN step")
    enter(f, "12")
    t.eq("pin_error_format", f.view().message, "short PIN shows the format error")
    f.digit("1") : f.digit("2") : f.digit("3") : f.digit("4")
    t.eq(4, f.view().entered, "entered count is a number, not the digits")
    t.eq(false, Instr(1, FormatJson(f.view()), "1234") > 0, "view never contains the digits")
    f.submit()
    t.eq("pin_title_confirm", f.view().titleKey, "then asks to repeat")
    enter(f, "1235")
    t.eq("pin_error_mismatch", f.view().message, "mismatch restarts")
    t.eq("pin_title_new", f.view().titleKey, "mismatch returns to the new step")
    enter(f, "1234")
    enter(f, "1234")
    t.eq(true, f.done, "matching PINs finish")
    t.eq(true, sec.isPinSet(), "PIN stored")
    t.eq(0, Len(f.buffer) + Len(f.first), "buffers wiped on completion")
    ' verify: wrong then right
    sec.lock()
    v = Analo_PinFlow_create("verify", sec)
    enter(v, "0000")
    t.eq("pin_error_wrong", v.view().message, "wrong PIN message")
    t.eq(4, v.view().messageArg, "attempts left shown")
    enter(v, "1234")
    t.eq(true, v.done, "right PIN completes verify")
    ' lockout countdown
    sec.lock()
    l = Analo_PinFlow_create("verify", sec)
    for i = 1 to 5
        enter(l, "9999")
    end for
    t.eq("pin_error_locked", l.view().message, "fifth failure locks")
    t.eq(30, l.view().messageArg, "30 seconds shown")
    t.eq(true, l.locked(), "flow reports locked")
    clk.now = clk.now + 10500&
    t.eq(20, l.view().lockSeconds, "countdown rounds up")
    clk.now = clk.now + 30000&
    t.eq(false, l.locked(), "lock ends")
    ' change: verify current first
    sec.lock()
    clk.now = clk.now + 500000&
    c = Analo_PinFlow_create("change", sec)
    enter(c, "1234")
    t.eq("pin_title_new", c.view().titleKey, "change moves on after the current PIN")
    enter(c, "5678")
    enter(c, "5678")
    t.eq(true, c.done, "change completes")
    t.eq("Success", sec.verify("5678").result, "new PIN works")
    t.eq("pin_title_verify", Analo_PinFlow_create("change", sec).titleKey(), "change starts with verification")
    t.eq(2, Len(Analo_Pin_mask(2).Replace(" ", "")), "mask has one bullet per digit")
    t.eq("Try again in 5 seconds.", Analo_Profiles_format("Try again in %1$d seconds.", 5), "format substitutes")
end sub

sub SpecGrid(t as object)
    t.begin("navigation")
    t.eq(1, Analo_Grid_move(0, "right", 5, 4), "right")
    t.eq(0, Analo_Grid_move(0, "left", 5, 4), "left at edge stays")
    t.eq(3, Analo_Grid_move(3, "right", 5, 4), "right at row end stays")
    t.eq(4, Analo_Grid_move(0, "down", 5, 4), "down to second row")
    t.eq(4, Analo_Grid_move(3, "down", 5, 4), "down onto a short last row goes to the last item")
    t.eq(0, Analo_Grid_move(0, "up", 5, 4), "up at top stays")
    t.eq(11, Analo_Numpad_move(10, "right"), "numpad 0 to ok")
    t.eq(9, Analo_Numpad_move(10, "left"), "numpad 0 to delete")
    t.eq(10, Analo_Numpad_move(7, "down"), "numpad 8 down to 0")
    t.eq(1, Analo_Numpad_move(4, "up"), "numpad 5 up to 2")
    t.eq(2, Analo_Picker_tiles([{ id: "a" }], true).Count(), "managing adds the add tile")
    t.eq(1, Analo_Picker_tiles([{ id: "a" }], false).Count(), "no add tile when not managing")
    eight = []
    for i = 1 to 8
        eight.Push({ id: "p" + Str(i).Trim() })
    end for
    t.eq(8, Analo_Picker_tiles(eight, true).Count(), "no add tile at 8 profiles")
    t.eq(1, Analo_Picker_initialIndex([{ id: "a" }, { id: "b" }], "b"), "focus starts on the active profile")
    t.eq(0, Analo_Picker_initialIndex([{ id: "a" }], "zzz"), "unknown active falls back to first")
end sub

sub SpecManager(t as object)
    t.begin("profile-manager")
    fake = AnaloFake_new()
    store = AnaloStore_open(fake)
    seq = { n: 0 }
    mgr = Analo_ProfileManager_create({ store: store, seq: seq, newId: function() as string
        return "id" + Str(Rnd(100000)).Trim()
    end function })
    a = mgr.add("  Mom  ", "Administrator", 3, "Live")
    t.eq(true, a.ok, "add administrator")
    t.eq("Mom", a.profile.name, "name normalized")
    t.eq("name", mgr.add("mom", "Standard", 0, "Live").reason, "duplicate name refused")
    k = mgr.add("Kid", "Child", 99, "Movies")
    t.eq(0, k.profile.avatar, "bad avatar falls back to 0")
    t.eq("lastAdmin", mgr.remove(a.profile.id, k.profile.id).reason, "last administrator cannot be removed")
    t.eq("lastAdmin", mgr.update(a.profile.id, { role: "Standard" }).reason, "last administrator cannot be demoted")
    t.eq("active", mgr.remove(k.profile.id, k.profile.id).reason, "active profile cannot be removed")
    t.eq(true, mgr.update(k.profile.id, { name: "Kiddo", avatar: 5, role: "Guest" }).ok, "rename, avatar, role")
    t.eq("Kiddo", store.profiles.get(k.profile.id).name, "rename persisted")
    t.eq("name", mgr.update(k.profile.id, { name: "MOM" }).reason, "rename to taken name refused")
    t.eq(true, mgr.remove(k.profile.id, a.profile.id).ok, "remove a non-administrator")
    t.eq(1, mgr.list().Count(), "one profile left")
    t.eq("notFound", mgr.remove("nope", a.profile.id).reason, "unknown profile")
    for i = 1 to 7
        mgr.add("P" + Str(i).Trim(), "Standard", 0, "Live")
    end for
    t.eq("limit", mgr.add("Ninth", "Standard", 0, "Live").reason, "ninth profile refused")
end sub
