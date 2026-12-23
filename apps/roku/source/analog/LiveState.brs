' ANALO live screen state: pure logic (no SceneGraph). Port of the analog parts of AnalogViewModel.kt (onAction,
' toggleInfo, hideInfo, typeDigit, startDial, dial*, commitNumber, cancelNumber, previousChannel) plus the Roku
' BACK rule of ADR 013 option A. Depends on source/analog/AnalogNavigation.brs.
'
' ui state: { analog, infoVisible, infoRevision, numberEntry (invalid or entry), categoryBannerVisible,
'             menuOpen, exitDialogOpen, exitRequested, playback: "idle"|"loading"|"playing"|"error" }
' Every function returns a new ui state (or the same object when nothing changed).

function AnaloLive_timing() as object
    ' overlay, typing and notFound are Android values (AnalogScreen.kt); settle is a Roku proposal.
    return { overlaySeconds: 3.0, typingSeconds: 1.5, notFoundSeconds: 1.6, settleSeconds: 0.3 }
end function

function AnaloLive_new(analog as object) as object
    return { analog: analog, infoVisible: false, infoRevision: 0, numberEntry: invalid, categoryBannerVisible: false, menuOpen: false, exitDialogOpen: false, exitRequested: false, playback: "idle" }
end function

function AnaloLive_with(ui as object, changes as object) as object
    n = {}
    for each pair in ui.items()
        n[pair.key] = pair.value
    end for
    for each pair in changes.items()
        n[pair.key] = pair.value
    end for
    return n
end function

' True when a modal (menu or dialog) owns the keys, so live navigation must not run.
function AnaloLive_isModal(ui as object) as boolean
    return ui.menuOpen or ui.exitDialogOpen
end function

function AnaloLive_onAction(ui as object, action as string) as object
    if AnaloLive_isModal(ui) then return ui
    nextState = AnaloAnalog_reduce(ui.analog, action)
    if AnaloAnalog_equal(nextState, ui.analog) then return ui
    a = AnaloAnalog_action()
    isCategory = action = a.NextCategory or action = a.PreviousCategory
    return AnaloLive_with(ui, { analog: nextState, infoVisible: true, infoRevision: ui.infoRevision + 1, playback: "loading", numberEntry: invalid, categoryBannerVisible: isCategory })
end function

function AnaloLive_toggleInfo(ui as object) as object
    if AnaloLive_isModal(ui) or AnaloAnalog_currentChannel(ui.analog) = invalid then return ui
    return AnaloLive_with(ui, { infoVisible: not ui.infoVisible, infoRevision: ui.infoRevision + 1 })
end function

function AnaloLive_hideInfo(ui as object, revision as integer) as object
    if ui.infoRevision <> revision then return ui
    return AnaloLive_with(ui, { infoVisible: false, categoryBannerVisible: false })
end function

function AnaloLive_ready(ui as object) as boolean
    return not AnaloLive_isModal(ui) and AnaloAnalog_channelNumbers(ui.analog).count() > 0
end function

function AnaloLive_tuned(ui as object, nextState as object) as object
    return AnaloLive_with(ui, { analog: nextState, infoVisible: true, infoRevision: ui.infoRevision + 1, playback: "loading", numberEntry: invalid, categoryBannerVisible: false })
end function

function AnaloLive_typeDigit(ui as object, digit as integer) as object
    if not AnaloLive_ready(ui) then return ui
    base = ui.numberEntry
    if base = invalid then base = AnaloAnalog_entryNew()
    entry = AnaloAnalog_entryTyped(base, digit)
    if entry.digits = ""
        if ui.numberEntry = invalid then return ui
        return AnaloLive_with(ui, { numberEntry: entry })
    end if
    if not entry.dialing and AnaloAnalog_entryIsUnambiguous(entry, AnaloAnalog_channelNumbers(ui.analog)) then return AnaloLive_commit(ui, entry)
    return AnaloLive_with(ui, { numberEntry: entry, infoVisible: false })
end function

function AnaloLive_startDial(ui as object) as object
    if not AnaloLive_ready(ui) then return ui
    return AnaloLive_with(ui, { numberEntry: AnaloAnalog_entryDial(), infoVisible: false })
end function

' Quick-menu shortcut: close the menu and open the dial in one step.
function AnaloLive_openDialFromMenu(ui as object) as object
    return AnaloLive_startDial(AnaloLive_with(ui, { menuOpen: false }))
end function

function AnaloLive_dialSpin(ui as object, delta as integer) as object
    if ui.numberEntry = invalid or not ui.numberEntry.dialing then return ui
    return AnaloLive_with(ui, { numberEntry: AnaloAnalog_entrySpin(ui.numberEntry, delta) })
end function

function AnaloLive_dialMore(ui as object) as object
    if ui.numberEntry = invalid or not ui.numberEntry.dialing then return ui
    return AnaloLive_with(ui, { numberEntry: AnaloAnalog_entryMoreDigits(ui.numberEntry) })
end function

' LEFT while dialing: removes a digit; the dial closes when none is left.
function AnaloLive_dialFewer(ui as object) as object
    if ui.numberEntry = invalid or not ui.numberEntry.dialing then return ui
    return AnaloLive_with(ui, { numberEntry: AnaloAnalog_entryFewerDigits(ui.numberEntry) })
end function

' OK, or the typing pause elapsed: tune to the entered number if an authorized channel has it.
function AnaloLive_commitNumber(ui as object) as object
    entry = ui.numberEntry
    if entry = invalid then return ui
    if entry.notFound then return AnaloLive_with(ui, { numberEntry: invalid })
    return AnaloLive_commit(ui, entry)
end function

function AnaloLive_commit(ui as object, entry as object) as object
    number = AnaloAnalog_entryValue(entry)
    if number = invalid then return AnaloLive_with(ui, { numberEntry: invalid })
    nextState = AnaloAnalog_withNumber(ui.analog, number)
    if nextState = invalid
        if entry.dialing then return AnaloLive_with(ui, { numberEntry: entry })
        return AnaloLive_with(ui, { numberEntry: AnaloAnalog_entryWith(entry.digits, false, true) })
    end if
    if AnaloAnalog_equal(nextState, ui.analog) then return AnaloLive_with(ui, { numberEntry: invalid, infoVisible: true, infoRevision: ui.infoRevision + 1 })
    return AnaloLive_tuned(ui, nextState)
end function

function AnaloLive_cancelNumber(ui as object) as object
    return AnaloLive_with(ui, { numberEntry: invalid })
end function

' Back to the channel watched before this one.
function AnaloLive_previousChannel(ui as object) as object
    if AnaloLive_isModal(ui) then return ui
    n = AnaloAnalog_withPreviousChannel(ui.analog)
    if n = invalid then return ui
    return AnaloLive_tuned(ui, n)
end function

function AnaloLive_openMenu(ui as object) as object
    if ui.menuOpen or ui.exitDialogOpen then return ui
    return AnaloLive_with(ui, { menuOpen: true, numberEntry: invalid, infoVisible: false, categoryBannerVisible: false })
end function

function AnaloLive_closeMenu(ui as object) as object
    return AnaloLive_with(ui, { menuOpen: false })
end function

function AnaloLive_confirmExit(ui as object) as object
    return AnaloLive_with(ui, { exitDialogOpen: false, exitRequested: true })
end function

function AnaloLive_cancelExit(ui as object) as object
    return AnaloLive_with(ui, { exitDialogOpen: false })
end function

' BACK (ADR 013 option A). Always does something, never traps: cancels a number entry, closes the menu, closes the
' dialog, otherwise shows the single "Exit ANALO?" dialog. Exiting needs a choice on the dialog (OK on Exit).
function AnaloLive_back(ui as object) as object
    if ui.numberEntry <> invalid then return AnaloLive_cancelNumber(ui)
    if ui.menuOpen then return AnaloLive_closeMenu(ui)
    if ui.exitDialogOpen then return AnaloLive_cancelExit(ui)
    return AnaloLive_with(ui, { exitDialogOpen: true, infoVisible: false, categoryBannerVisible: false })
end function

' Roku key id to digit: keyboards and the mobile app send "Lit_5"; invalid for anything else.
function AnaloLive_digitOfKey(key as string) as dynamic
    if Len(key) = 5 and Left(key, 4) = "Lit_"
        c = Asc(Right(key, 1))
        if c >= 48 and c <= 57 then return c - 48
    end if
    return invalid
end function

' Maps a key press on the live picture (no modal open) to a new state. Returns { ui, handled }.
' Keys: up/down channel, left/right category, OK info, options opens the menu, back per AnaloLive_back.
function AnaloLive_onKey(ui as object, key as string) as object
    a = AnaloAnalog_action()
    digit = AnaloLive_digitOfKey(key)
    if key = "back" then return { ui: AnaloLive_back(ui), handled: true }
    if AnaloLive_isModal(ui) then return { ui: ui, handled: false }
    if key = "options" then return { ui: AnaloLive_openMenu(ui), handled: true }
    if digit <> invalid then return { ui: AnaloLive_typeDigit(ui, digit), handled: true }
    entry = ui.numberEntry
    if entry <> invalid and entry.dialing
        if key = "up" then return { ui: AnaloLive_dialSpin(ui, 1), handled: true }
        if key = "down" then return { ui: AnaloLive_dialSpin(ui, -1), handled: true }
        if key = "right" then return { ui: AnaloLive_dialMore(ui), handled: true }
        if key = "left"
            n = AnaloAnalog_entryFewerDigits(entry)
            if n = invalid then return { ui: AnaloLive_cancelNumber(ui), handled: true }
            return { ui: AnaloLive_with(ui, { numberEntry: n }), handled: true }
        end if
        if key = "OK" then return { ui: AnaloLive_commitNumber(ui), handled: true }
        return { ui: ui, handled: false }
    end if
    if entry <> invalid and key = "OK" then return { ui: AnaloLive_commitNumber(ui), handled: true }
    if key = "up" then return { ui: AnaloLive_onAction(ui, a.PreviousChannel), handled: true }
    if key = "down" then return { ui: AnaloLive_onAction(ui, a.NextChannel), handled: true }
    if key = "left" then return { ui: AnaloLive_onAction(ui, a.PreviousCategory), handled: true }
    if key = "right" then return { ui: AnaloLive_onAction(ui, a.NextCategory), handled: true }
    if key = "OK" then return { ui: AnaloLive_toggleInfo(ui), handled: true }
    return { ui: ui, handled: false }
end function

' Two-digit channel number as Android's channel_number_format (%02d); empty when the channel has no number.
function AnaloLive_formatNumber(number as dynamic) as string
    if not AnaloAnalog_isInt(number) then return ""
    text = Str(number).trim()
    if Len(text) < 2 then text = "0" + text
    return text
end function

' Fills Android-style placeholders (%1$d, %2$d, %1$s...) from args. Roku has no format(), so the locale text keeps
' the Android placeholders and this substitutes them.
function AnaloLive_format(template as string, args as object) as string
    out = template
    for i = 0 to args.count() - 1
        v = args[i]
        if AnaloAnalog_isInt(v) then v = Str(v).trim()
        n = Str(i + 1).trim()
        out = out.Replace("%" + n + "$d", v)
        out = out.Replace("%" + n + "$s", v)
    end for
    return out
end function

' What the number panel shows under the digits: { shown, missNumber, matchName }.
'   shown: the digits ("0" while empty); missNumber: the number to name in "No channel N" or invalid;
'   matchName: the matching channel's name or "".
function AnaloLive_numberPanel(entry as object, match as dynamic) as object
    shown = entry.digits
    if shown = "" then shown = "0"
    value = AnaloAnalog_entryValue(entry)
    miss = invalid
    if entry.notFound or (entry.dialing and value <> invalid and match = invalid)
        miss = value
        if miss = invalid then miss = 0
    end if
    name = ""
    if miss = invalid and match <> invalid then name = match.name
    return { shown: shown, missNumber: miss, matchName: name }
end function
