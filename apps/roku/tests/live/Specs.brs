' Specs replicating core/domain AnalogNavigationTest.kt and ChannelNumberTest.kt, plus the live UI state.
' Host-side only (brs-node): proves the logic, not behavior on a Roku.

function LCh(id as string, number = invalid as dynamic) as object
    return { id: id, number: number, name: id, logo: invalid, epgId: invalid }
end function

function LCat(id as string, channels as object) as object
    return { id: id, name: id, channels: channels }
end function

function LSimple(id as string, ids as object) as object
    list = []
    for each c in ids
        list.push(LCh(c))
    end for
    return LCat(id, list)
end function

sub SpecNavigation(t as object)
    t.begin("navigation")
    a = AnaloAnalog_action()
    news = LSimple("news", ["n1", "n2", "n3"])
    kids = LSimple("kids", ["k1", "k2"])
    empty = LSimple("empty", [])

    s = AnaloAnalog_initial([news, kids])
    t.eq("n1", s.channelId, "I01 initial channel")
    s = AnaloAnalog_reduce(s, a.NextChannel)
    t.eq("n2", s.channelId, "I01 down moves to next")
    s = AnaloAnalog_reduce(s, a.PreviousChannel)
    t.eq("n1", s.channelId, "I01 up moves to previous")

    s = AnaloAnalog_initial([news, kids])
    s = AnaloAnalog_reduce(AnaloAnalog_reduce(s, a.NextChannel), a.NextChannel)
    s = AnaloAnalog_reduce(s, a.NextCategory)
    t.eq("k1", s.channelId, "I02 next category starts at first channel")
    s = AnaloAnalog_reduce(s, a.PreviousCategory)
    t.eq("n3", s.channelId, "I02 category switch restores last channel")

    s = AnaloAnalog_initial([news, kids])
    t.eq("n3", AnaloAnalog_reduce(s, a.PreviousChannel).channelId, "I03 wraps channels")
    t.eq("kids", AnaloAnalog_reduce(s, a.PreviousCategory).categoryId, "I03 wraps categories")

    s = AnaloAnalog_initial([news, kids], false)
    t.ok(AnaloAnalog_equal(s, AnaloAnalog_reduce(s, a.PreviousChannel)), "I03 no wraparound stays at channel edge")
    t.ok(AnaloAnalog_equal(s, AnaloAnalog_reduce(s, a.PreviousCategory)), "I03 no wraparound stays at category edge")

    s = AnaloAnalog_initial([news, empty, kids])
    t.eq("kids", AnaloAnalog_reduce(s, a.NextCategory).categoryId, "I03 empty categories are skipped")
    single = AnaloAnalog_initial([LSimple("one", ["a"])])
    t.ok(AnaloAnalog_equal(single, AnaloAnalog_reduce(single, a.NextChannel)), "single channel does not retune")
    t.ok(AnaloAnalog_equal(single, AnaloAnalog_reduce(single, a.NextCategory)), "single category does not move")

    s = AnaloAnalog_initial([empty])
    t.eq(invalid, s.categoryId, "no authorized channels: no category")
    t.eq(invalid, s.channelId, "no authorized channels: no channel")
    t.ok(AnaloAnalog_equal(s, AnaloAnalog_reduce(s, a.NextChannel)), "empty state is stable")

    s = AnaloAnalog_reduce(AnaloAnalog_initial([news, kids]), a.NextChannel)
    changed = AnaloAnalog_make([LSimple("news", ["n1", "n3"]), kids], s.categoryId, s.channelId, s.lastByCategory, s.wraparound, s.previousChannelId)
    t.eq("n2", changed.channelId, "precondition: n2 selected")
    t.eq("n1", AnaloAnalog_normalized(changed).channelId, "normalizing after a catalog change drops the removed channel")

    ' Case-sensitive ids: "A" and "a" are different channels.
    cs = AnaloAnalog_initial([LSimple("c", ["A", "a"])])
    t.eq("a", AnaloAnalog_reduce(cs, a.NextChannel).channelId, "ids are case sensitive")
end sub

sub SpecRestore(t as object)
    t.begin("restore")
    base = AnaloAnalog_initial([LSimple("a", ["a1", "a2"]), LSimple("b", ["b1", "b2"])])
    ok = AnaloAnalog_restored(base, "b", "b2", { a: "a2" })
    t.eq("b2", ok.channelId, "restores the remembered selection")
    t.eq("a2", AnaloAnalog_reduce(ok, AnaloAnalog_action().PreviousCategory).channelId, "restores the remembered channel of the other category")
    gone = AnaloAnalog_restored(base, "zzz", "nope", {})
    t.eq("a1", gone.channelId, "falls back when the selection vanished")
end sub

function LNumState() as object
    news = LCat("news", [LCh("a", 7), LCh("b", 70), LCh("c", 900)])
    kids = LCat("kids", [LCh("d", 12), LCh("e", invalid)])
    return AnaloAnalog_initial([news, kids])
end function

sub SpecChannelNumber(t as object)
    t.begin("channel number")
    s = LNumState()
    t.eq("d", AnaloAnalog_channelByNumber(s, 12).id, "lookup finds numbered channels across categories")
    nums = AnaloAnalog_channelNumbers(s)
    t.eq(4, nums.count(), "four distinct numbers")
    t.eq(invalid, AnaloAnalog_channelByNumber(s, 5), "unknown number")
    t.eq("kids", AnaloAnalog_withNumber(s, 12).categoryId, "withNumber switches category")
    t.eq(invalid, AnaloAnalog_withNumber(s, 13), "withNumber is invalid for a missing number")

    news = LCat("news", [LCh("a", 7), LCh("b", 70), LCh("c", 900)])
    kids = LCat("kids", [LCh("d", 12), LCh("e", invalid)])
    fav = LCat(AnaloAnalog_favoritesId(), [LCh("c", 900)])
    fromKids = AnaloAnalog_withNumber(AnaloAnalog_initial([fav, news, kids]), 12)
    t.eq("news", AnaloAnalog_withNumber(fromKids, 900).categoryId, "favorites never hide the home category")
    t.eq(AnaloAnalog_favoritesId(), AnaloAnalog_withNumber(AnaloAnalog_initial([fav, news, kids]), 900).categoryId, "inside Favorites a favorite stays in Favorites")

    filtered = AnaloAnalog_initial([LCat("news", [LCh("a", 7)])])
    t.eq(invalid, AnaloAnalog_channelByNumber(filtered, 900), "unauthorized channels are absent from the lookup")
    t.eq(1, AnaloAnalog_channelNumbers(filtered).count(), "unauthorized numbers are not listed")

    s = LNumState()
    t.eq(invalid, AnaloAnalog_withPreviousChannel(s), "no previous channel at first")
    s = AnaloAnalog_withNumber(s, 900)
    t.eq("a", s.previousChannelId, "previous is a after tuning 900")
    s = AnaloAnalog_withNumber(s, 7)
    t.eq("c", s.previousChannelId, "previous is c after tuning 7")
    s = AnaloAnalog_withPreviousChannel(s)
    t.eq("c", s.channelId, "recall goes to c")
    s = AnaloAnalog_withPreviousChannel(s)
    t.eq("a", s.channelId, "recall alternates back to a")

    s = AnaloAnalog_initial([LSimple("x", ["x1"]), LSimple("empty", []), LSimple("y", ["y1"])])
    p = AnaloAnalog_categoryPosition(s)
    t.eq(1, p.index, "category position index counts only navigable categories")
    t.eq(2, p.count, "category position count")
    p = AnaloAnalog_categoryPosition(AnaloAnalog_reduce(s, AnaloAnalog_action().NextCategory))
    t.eq(2, p.index, "second category position")
end sub

sub SpecNumberEntry(t as object)
    t.begin("number entry")
    nums = AnaloAnalog_channelNumbers(LNumState())
    e = AnaloAnalog_entryNew()
    seven = AnaloAnalog_entryTyped(e, 7)
    t.eq(false, AnaloAnalog_entryIsUnambiguous(seven, nums), "7 waits because 70 exists")
    t.eq(true, AnaloAnalog_entryIsUnambiguous(AnaloAnalog_entryTyped(seven, 0), nums), "70 is unambiguous")
    nine = AnaloAnalog_entryTyped(AnaloAnalog_entryTyped(e, 9), 0)
    t.eq(false, AnaloAnalog_entryIsUnambiguous(nine, nums), "90 is not a channel")
    t.eq(true, AnaloAnalog_entryIsUnambiguous(AnaloAnalog_entryTyped(nine, 0), nums), "900 is unambiguous")
    t.eq(true, AnaloAnalog_entryIsUnambiguous(AnaloAnalog_entryTyped(AnaloAnalog_entryTyped(e, 1), 2), nums), "12 is unambiguous")

    t.eq("", AnaloAnalog_entryTyped(e, 0).digits, "leading zero is ignored")
    full = e
    for d = 1 to 9
        full = AnaloAnalog_entryTyped(full, d)
    end for
    t.eq("12345", full.digits, "at most five digits")
    t.eq("4", AnaloAnalog_entryTyped(AnaloAnalog_entryWith("12", false, true), 4).digits, "typing restarts after a miss")

    d = AnaloAnalog_entryDial()
    t.eq(invalid, AnaloAnalog_entryValue(d), "dial starts at zero (no value)")
    d = AnaloAnalog_entrySpin(d, -1)
    t.eq("9", d.digits, "spin down wraps 0 to 9")
    d = AnaloAnalog_entryMoreDigits(AnaloAnalog_entryMoreDigits(d))
    t.eq(900, AnaloAnalog_entryValue(d), "9 then two more digits is 900")
    t.eq("901", AnaloAnalog_entrySpin(d, 1).digits, "spin up")
    t.eq("909", AnaloAnalog_entrySpin(d, -1).digits, "spin down wraps")
    t.eq("90", AnaloAnalog_entryFewerDigits(d).digits, "fewer removes a digit")
    t.eq(invalid, AnaloAnalog_entryFewerDigits(AnaloAnalog_entryDial()), "fewer on a single digit closes the dial")
    many = AnaloAnalog_entryDial()
    for i = 1 to 9
        many = AnaloAnalog_entryMoreDigits(many)
    end for
    t.eq(5, Len(many.digits), "dial is capped at five digits")
end sub

function LTwoCats() as object
    news = LCat("news", [LCh("a", 7), LCh("b", 70), LCh("c", 900)])
    kids = LCat("kids", [LCh("d", 12), LCh("e", invalid)])
    return AnaloLive_new(AnaloAnalog_initial([news, kids]))
end function

sub SpecLiveState(t as object)
    t.begin("live state")
    ui = LTwoCats()
    t.eq(false, ui.infoVisible, "overlay hidden at start (full-screen video)")
    ui = AnaloLive_onAction(ui, "NextChannel")
    t.eq("b", ui.analog.channelId, "down tunes the next channel")
    t.eq(true, ui.infoVisible, "navigation shows the overlay")
    t.eq("loading", ui.playback, "navigation sets loading")
    t.eq(false, ui.categoryBannerVisible, "no category banner on channel change")
    rev = ui.infoRevision
    stale = AnaloLive_hideInfo(ui, rev - 1)
    t.eq(true, stale.infoVisible, "a stale hide timer is ignored")
    t.eq(false, AnaloLive_hideInfo(ui, rev).infoVisible, "the current hide timer hides the overlay")
    ui = AnaloLive_onAction(ui, "NextCategory")
    t.eq("kids", ui.analog.categoryId, "right changes category")
    t.eq(true, ui.categoryBannerVisible, "category banner on category change")
    t.eq(false, AnaloLive_toggleInfo(ui).infoVisible, "OK hides the overlay")

    ' Typing: 7 waits, 0 commits at once (70), 1.5 s pause commits otherwise.
    ui = LTwoCats()
    ui = AnaloLive_typeDigit(ui, 7)
    t.eq("7", ui.numberEntry.digits, "typed 7 waits for more digits")
    ui = AnaloLive_typeDigit(ui, 0)
    t.eq(invalid, ui.numberEntry, "70 commits at once")
    t.eq("b", ui.analog.channelId, "70 tunes channel b")
    ui = AnaloLive_typeDigit(AnaloLive_typeDigit(LTwoCats(), 5), 5)
    t.eq(true, ui.numberEntry.digits = "55", "55 typed")
    ui = AnaloLive_commitNumber(ui)
    t.eq(true, ui.numberEntry.notFound, "a number with no channel is flagged not found")
    t.eq("a", ui.analog.channelId, "a miss does not retune")
    t.eq(invalid, AnaloLive_commitNumber(ui).numberEntry, "the not-found state clears")
    t.eq("3", AnaloLive_typeDigit(ui, 3).numberEntry.digits, "next digit starts afresh after a miss")
    ui = AnaloLive_onAction(AnaloLive_typeDigit(LTwoCats(), 7), "NextChannel")
    t.eq(invalid, ui.numberEntry, "an arrow key cancels the entry and acts normally")
    t.eq("b", ui.analog.channelId, "arrow acts after cancelling")

    ' Dial.
    ui = AnaloLive_startDial(LTwoCats())
    t.eq(true, ui.numberEntry.dialing, "dial opens")
    ui = AnaloLive_dialSpin(ui, -1)
    ui = AnaloLive_dialMore(AnaloLive_dialMore(ui))
    t.eq("900", ui.numberEntry.digits, "dial reaches 900")
    ui = AnaloLive_commitNumber(ui)
    t.eq("c", ui.analog.channelId, "OK tunes 900")
    ui = AnaloLive_startDial(ui)
    ui = AnaloLive_dialMore(AnaloLive_dialSpin(ui, 1))
    t.eq("10", ui.numberEntry.digits, "dial 10")
    ui = AnaloLive_commitNumber(ui)
    t.eq(true, ui.numberEntry <> invalid and not ui.numberEntry.notFound, "dial keeps open on a miss (no timeout)")
    t.eq("c", ui.analog.channelId, "dial miss does not retune")
    t.eq("a", AnaloLive_previousChannel(AnaloLive_with(AnaloLive_commitNumber(AnaloLive_dialSpin(AnaloLive_startDial(LTwoCats()), 7)), {})).analog.channelId, "previous channel after dial to 7 keeps a")

    ' Channel without numbers: no direct access.
    nonum = AnaloLive_new(AnaloAnalog_initial([LSimple("x", ["x1", "x2"])]))
    t.eq(invalid, AnaloLive_typeDigit(nonum, 1).numberEntry, "typing is ignored without numbered channels")
    t.eq(invalid, AnaloLive_startDial(nonum).numberEntry, "dial is unavailable without numbered channels")
end sub

sub SpecKeys(t as object)
    t.begin("keys and BACK")
    ui = LTwoCats()
    r = AnaloLive_onKey(ui, "down")
    t.eq("b", r.ui.analog.channelId, "down key")
    r = AnaloLive_onKey(ui, "up")
    t.eq("c", r.ui.analog.channelId, "up key wraps to the last channel")
    r = AnaloLive_onKey(ui, "right")
    t.eq("kids", r.ui.analog.categoryId, "right key")
    r = AnaloLive_onKey(ui, "OK")
    t.eq(true, r.ui.infoVisible, "OK shows the overlay")
    r = AnaloLive_onKey(ui, "Lit_7")
    t.eq("7", r.ui.numberEntry.digits, "literal digit key types a digit")
    t.eq(invalid, AnaloLive_digitOfKey("Lit_x"), "non-digit literal")
    t.eq(false, AnaloLive_onKey(ui, "play").handled, "unhandled keys bubble")

    ' ADR 013 option A.
    r = AnaloLive_onKey(ui, "back")
    t.eq(true, r.handled, "BACK is handled")
    t.eq(true, r.ui.exitDialogOpen, "BACK on live opens the single exit dialog")
    t.eq(false, r.ui.menuOpen, "BACK does not open the quick menu")
    t.eq(false, r.ui.exitRequested, "BACK alone does not exit")
    r2 = AnaloLive_onKey(r.ui, "back")
    t.eq(false, r2.ui.exitDialogOpen, "BACK on the dialog dismisses it (never trapped)")
    t.eq(false, AnaloLive_onKey(r.ui, "down").handled, "live keys do not run behind the dialog")
    t.eq(true, AnaloLive_confirmExit(r.ui).exitRequested, "confirming exits")
    t.eq(false, AnaloLive_confirmExit(r.ui).exitDialogOpen, "the dialog closes on confirm")

    m = AnaloLive_onKey(ui, "options")
    t.eq(true, m.ui.menuOpen, "options key (*) opens the quick menu")
    t.eq(false, AnaloLive_onKey(m.ui, "down").handled, "live keys do not run behind the menu")
    t.eq(false, AnaloLive_onKey(m.ui, "back").ui.menuOpen, "BACK closes the menu")
    t.eq(false, AnaloLive_onKey(m.ui, "back").ui.exitDialogOpen, "BACK from the menu does not also open the dialog")
    d = AnaloLive_onKey(AnaloLive_onKey(ui, "back").ui, "options")
    t.eq(false, d.ui.menuOpen, "the menu does not open behind the dialog")
    n = AnaloLive_onKey(AnaloLive_onKey(ui, "Lit_7").ui, "back")
    t.eq(invalid, n.ui.numberEntry, "BACK cancels a number entry first")
    t.eq(false, n.ui.exitDialogOpen, "cancelling a number entry does not open the dialog")
    t.eq(false, AnaloLive_openDialFromMenu(m.ui).menuOpen, "dial from the menu closes it")
    t.eq(true, AnaloLive_openDialFromMenu(m.ui).numberEntry.dialing, "dial from the menu opens the dial")

    ' Empty catalog: BACK still reaches the dialog; options still opens the menu.
    empty = AnaloLive_new(AnaloAnalog_initial([]))
    t.eq(true, AnaloLive_onKey(empty, "back").ui.exitDialogOpen, "empty state: BACK shows the exit dialog")
    t.eq(true, AnaloLive_onKey(empty, "options").ui.menuOpen, "empty state: options opens the menu")
    t.eq("07", AnaloLive_formatNumber(7), "channel number format 07")
    t.eq("900", AnaloLive_formatNumber(900), "channel number format 900")
    t.eq("", AnaloLive_formatNumber(invalid), "no number, no text")
end sub

sub SpecFormat(t as object)
    t.begin("format and panel")
    t.eq("No channel 55", AnaloLive_format("No channel %1$d", [55]), "placeholder substitution")
    t.eq("3 / 12", AnaloLive_format("%1$d / %2$d", [3, 12]), "two placeholders")
    ui = LTwoCats()
    typed = AnaloAnalog_entryTyped(AnaloAnalog_entryTyped(AnaloAnalog_entryNew(), 1), 2)
    p = AnaloLive_numberPanel(typed, AnaloAnalog_channelByNumber(ui.analog, 12))
    t.eq("d", p.matchName, "panel names the matching authorized channel")
    t.eq("12", p.shown, "panel shows the digits")
    p = AnaloLive_numberPanel(AnaloAnalog_entryWith("55", false, true), invalid)
    t.eq(55, p.missNumber, "a miss names the number")
    p = AnaloLive_numberPanel(AnaloAnalog_entryDial(), invalid)
    t.eq("0", p.shown, "the dial starts at 0")
    t.eq(invalid, p.missNumber, "the dial shows no miss at 0")
    p = AnaloLive_numberPanel(AnaloAnalog_entryWith("10", false, false), invalid)
    t.eq(invalid, p.missNumber, "typing without a result shows no miss yet")
end sub
