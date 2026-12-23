' Source entry form. State lives in m.draft (secrets): it is never printed, never copied into a field the screen
' shows, and is cleared after a save and when leaving the form. The screen shows the host and "Entered" markers only.

sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    bg.color = t.colors.background
    m.title = m.top.findNode("title")
    m.title.color = t.colors.textPrimary
    m.title.translation = [t.safe.x, t.safe.y]
    m.rows = m.top.findNode("rows")
    m.status = m.top.findNode("status")
    m.note = m.top.findNode("note")
    m.status.width = t.safe.width
    m.note.width = t.safe.width
    m.note.color = t.colors.textMuted
    m.draft = SourceForm_emptyDraft("xtream")
    m.statusText = ""
    m.statusKind = "none"
    m.buttons = []
    m.index = 0
    refresh()
    focusRow(0)
end sub

function SourceForm_emptyDraft(kind as String) as Object
    return { type: kind, server: "", username: "", password: "", url: "" }
end function

' Rebuilds the rows from the draft and the current source. Re-entrant: keeps the focused row index.
sub refresh()
    if m.rows = invalid then return
    t = m.tokens
    m.title.text = AnaloUi_tr("settings_source_heading")
    m.rows.removeChildrenIndex(m.rows.getChildCount(), 0)
    m.buttons = []
    y = t.safe.y + 120
    ids = SourceSetup_rows(m.draft.type)
    for each id in ids
        b = m.rows.createChild("AnaloButton")
        b.id = id
        b.variant = "secondary"
        if id = "save" then b.variant = "primary"
        b.minWidth = 960
        b.text = rowText(id)
        b.observeField("activated", "onRowActivated")
        b.translation = [t.safe.x, y]
        y = y + b.measuredSize[1] + t.spacing.s
        m.buttons.push(b)
    end for
    m.status.translation = [t.safe.x, y + t.spacing.s]
    paintStatus()
    m.note.text = AnaloUi_tr("settings_secrets_note")
    m.note.translation = [t.safe.x, t.safe.y + t.safe.height - 120]
    if m.index >= m.buttons.count() then m.index = m.buttons.count() - 1
end sub

function rowText(id as String) as String
    d = m.draft
    if id = "type" then return AnaloUi_tr("settings_source_heading") + ": " + AnaloUi_tr(SourceSetup_typeKey(d.type))
    if id = "server" then return AnaloUi_tr("field_server") + ": " + valueMarker(SourceSetup_hostOnly(SourceSetup_normalizeServer(d.server)), d.server)
    if id = "url" then return AnaloUi_tr("field_m3u_url") + ": " + valueMarker(SourceSetup_hostOnly(SourceSetup_normalizeM3u(d.url)), d.url)
    if id = "username" then return AnaloUi_tr("field_username") + ": " + valueMarker("", d.username)
    if id = "password" then return AnaloUi_tr("field_password") + ": " + passwordMarker(d.password)
    if id = "test" then return AnaloUi_tr("action_test")
    if id = "save" then return AnaloUi_tr("action_save")
    return AnaloUi_tr("action_back")
end function

' Host when the value parses as a URL; otherwise "Entered" or "Not set". Never the raw value.
function valueMarker(safeHost as String, raw as String) as String
    if safeHost <> "" then return safeHost
    if SourceSetup_trim(raw) <> "" then return AnaloUi_tr("source_field_set")
    return AnaloUi_tr("source_field_empty")
end function

function passwordMarker(raw as String) as String
    mask = SourceSetup_mask(raw)
    if mask = "" then return AnaloUi_tr("source_field_empty")
    return mask
end function

sub paintStatus()
    c = m.tokens.colors
    m.status.text = m.statusText
    if m.statusText = "" then m.status.text = currentText()
    if m.statusKind = "error"
        m.status.color = c.error
    else if m.statusKind = "ok"
        m.status.color = c.success
    else
        m.status.color = c.textSecondary
    end if
end sub

' Settings-style line for the stored source: type and host only. "" when there is none.
function currentText() as String
    cur = m.top.current
    if cur = invalid or cur.type = invalid or cur.host = invalid then return ""
    return SourceSetup_format(AnaloUi_tr("settings_current"), [AnaloUi_tr(SourceSetup_typeKey(cur.type)), SourceSetup_hostOnly(cur.host)])
end function

sub setStatus(kind as String, text as String)
    m.statusKind = kind
    m.statusText = text
    paintStatus()
end sub

sub focusRow(idx as Integer)
    if m.buttons.count() = 0 then return
    if idx < 0 then idx = 0
    if idx > m.buttons.count() - 1 then idx = m.buttons.count() - 1
    m.index = idx
    m.buttons[idx].setFocus(true)
end sub

sub onRowActivated(event as Object)
    id = event.getRoSGNode().id
    if id = "type"
        toggleType()
    else if id = "test"
        runAction("test")
    else if id = "save"
        runAction("save")
    else if id = "back"
        leave()
    else
        openKeyboard(id)
    end if
end sub

sub toggleType()
    kind = "m3u"
    if m.draft.type = "m3u" then kind = "xtream"
    m.draft = SourceForm_emptyDraft(kind)
    setStatus("none", "")
    refresh()
    focusRow(0)
end sub

' Test connection and Save share validation: invalid drafts never reach the ports.
sub runAction(which as String)
    if m.top.busy then return
    config = SourceSetup_toConfig(m.draft)
    issues = SourceSetup_validate(config)
    if issues.Count() > 0
        parts = []
        for each issue in issues
            parts.Push(AnaloUi_tr(SourceSetup_issueKey(issue)))
        end for
        setStatus("error", parts.Join(" "))
        return
    end if
    m.top.busy = true
    if which = "test"
        setStatus("none", AnaloUi_tr("source_test_working"))
        m.top.testRequest = { config: config }
    else
        setStatus("none", AnaloUi_tr("source_saving"))
        m.top.saveRequest = { config: config }
    end if
end sub

sub onTestResult()
    r = m.top.testResult
    m.top.busy = false
    if r <> invalid and r.ok = true
        setStatus("ok", AnaloUi_tr("source_test_ok"))
    else
        setStatus("error", AnaloUi_tr(SourceSetup_errorKey(errorOf(r))))
    end if
end sub

sub onSaveResult()
    r = m.top.saveResult
    m.top.busy = false
    if r <> invalid and r.ok = true
        ' Secrets leave the form as soon as they are stored (same as Android).
        m.draft = SourceForm_emptyDraft(m.draft.type)
        setStatus("ok", AnaloUi_tr("source_saved"))
        refresh()
        focusRow(m.index)
        m.top.sourceSaved = true
    else
        setStatus("error", AnaloUi_tr(SourceSetup_errorKey(errorOf(r))))
    end if
end sub

function errorOf(r as Dynamic) as Dynamic
    if r <> invalid and r.error <> invalid then return r.error
    return "invalid"
end function

' One value in, from the keyboard or any other entry adapter (for example a phone page, ROKU.md option C).
sub onEntry()
    e = m.top.entry
    if e = invalid or e.field = invalid then return
    f = e.field
    v = e.value
    if not SourceSetup_isString(v) then return
    if f = "type"
        if v = "m3u" or v = "xtream"
            if v <> m.draft.type
                m.draft = SourceForm_emptyDraft(v)
                refresh()
            end if
        end if
        return
    end if
    if f = "server" or f = "username" or f = "password" or f = "url"
        m.draft[f] = v
        setStatus("none", "")
        refresh()
        focusRow(m.index)
    end if
end sub

' On-device keyboard (ADR 012: option A first). StandardKeyboardDialog is a firmware dialog; this code path
' cannot run on the host and has not been run on a device.
sub openKeyboard(id as String)
    dlg = CreateObject("roSGNode", "StandardKeyboardDialog")
    if dlg = invalid
        setStatus("error", AnaloUi_tr("error_invalid_config"))
        return
    end if
    m.fieldBeingEdited = id
    dlg.title = fieldLabel(id)
    seed = ""
    if id = "server" or id = "url" then seed = SourceSetup_urlSeed(m.draft[id])
    ' Existing secrets are not shown again: the keyboard starts empty for username and password.
    dlg.text = seed
    dlg.buttons = [AnaloUi_tr("profiles_done"), AnaloUi_tr("action_cancel")]
    if id = "password" and dlg.textEditBox <> invalid then dlg.textEditBox.secureMode = true
    dlg.observeFieldScoped("buttonSelected", "onKeyboardButton")
    m.dialog = dlg
    m.top.getScene().dialog = dlg
end sub

function fieldLabel(id as String) as String
    if id = "server" then return AnaloUi_tr("field_server")
    if id = "url" then return AnaloUi_tr("field_m3u_url")
    if id = "username" then return AnaloUi_tr("field_username")
    return AnaloUi_tr("field_password")
end function

sub onKeyboardButton()
    dlg = m.dialog
    if dlg = invalid then return
    if dlg.buttonSelected = 0
        m.top.entry = { field: m.fieldBeingEdited, value: dlg.text }
    end if
    dlg.text = ""
    dlg.close = true
    m.dialog = invalid
    m.fieldBeingEdited = invalid
    ' refresh() (run by the entry above) rebuilt every row, so the focused button no longer exists and the
    ' firmware has nothing to restore focus to: without this the screen ignores every key (found on a device).
    focusRow(m.index)
end sub

sub leave()
    m.draft = SourceForm_emptyDraft(m.draft.type)
    m.top.backRequested = true
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "down"
        focusRow(m.index + 1)
        return true
    else if key = "up"
        focusRow(m.index - 1)
        return true
    else if key = "back"
        leave()
        return true
    end if
    return false
end function
