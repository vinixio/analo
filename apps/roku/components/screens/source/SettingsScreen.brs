' Settings skeleton. Shows the source as type and host only (never a secret). Editing a source and removing it go
' through the administrator gate port; removing also asks for confirmation first (fails closed when no dialog exists).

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
    m.info = m.top.findNode("info")
    m.info.color = t.colors.textSecondary
    m.info.width = t.safe.width
    m.buttons = []
    m.index = 0
    m.pending = invalid
    m.nextGateId = 0
    refresh()
    focusRow(0)
end sub

sub refresh()
    if m.rows = invalid then return
    t = m.tokens
    m.title.text = AnaloUi_tr("settings_title")
    m.rows.removeChildrenIndex(m.rows.getChildCount(), 0)
    m.buttons = []
    ids = ["back"]
    if m.top.isAdministrator
        ids = ["source"]
        if hasSource() then ids.Push("remove")
        ids.Push("language")
        ids.Push("back")
    end if
    y = t.safe.y + 120
    for each id in ids
        b = m.rows.createChild("AnaloButton")
        b.id = id
        b.variant = "secondary"
        b.minWidth = 960
        b.text = rowText(id)
        b.observeField("activated", "onRowActivated")
        b.translation = [t.safe.x, y]
        y = y + b.measuredSize[1] + t.spacing.s
        m.buttons.push(b)
    end for
    m.info.translation = [t.safe.x, y + t.spacing.m]
    if m.top.isAdministrator
        m.info.text = AnaloUi_tr("settings_about_heading") + ": " + SourceSetup_format(AnaloUi_tr("settings_about_version"), [m.top.versionText])
    else
        m.info.text = AnaloUi_tr("state_restricted_empty")
    end if
    if m.index >= m.buttons.count() then m.index = m.buttons.count() - 1
end sub

function hasSource() as Boolean
    cur = m.top.current
    return cur <> invalid and cur.type <> invalid and cur.host <> invalid
end function

function rowText(id as String) as String
    if id = "source"
        if not hasSource() then return AnaloUi_tr("settings_source_heading") + ": " + AnaloUi_tr("settings_none")
        cur = m.top.current
        return AnaloUi_tr("settings_source_heading") + ": " + SourceSetup_format(AnaloUi_tr("settings_current"), [AnaloUi_tr(SourceSetup_typeKey(cur.type)), SourceSetup_hostOnly(cur.host)])
    end if
    if id = "remove" then return AnaloUi_tr("action_remove")
    if id = "language" then return AnaloUi_tr("settings_language_heading") + ": " + AnaloUi_tr("language_name_" + SourceSetup_languageOf(m.top.language))
    return AnaloUi_tr("action_back")
end function

sub focusRow(idx as Integer)
    if m.buttons.count() = 0 then return
    if idx < 0 then idx = 0
    if idx > m.buttons.count() - 1 then idx = m.buttons.count() - 1
    m.index = idx
    m.buttons[idx].setFocus(true)
end sub

sub onRowActivated(event as Object)
    id = event.getRoSGNode().id
    if id = "source"
        requestGate("editSource")
    else if id = "remove"
        confirmRemove()
    else if id = "language"
        nextLang = "es"
        if SourceSetup_languageOf(m.top.language) = "es" then nextLang = "en"
        m.top.languageRequested = { language: nextLang }
    else
        m.top.backRequested = true
    end if
end sub

sub requestGate(action as String)
    if not m.top.isAdministrator then return
    m.nextGateId = m.nextGateId + 1
    m.pending = { id: "g" + m.nextGateId.ToStr(), action: action }
    m.top.gateRequest = { id: m.pending.id, action: action }
end sub

sub onGateResult()
    r = m.top.gateResult
    p = m.pending
    m.pending = invalid
    if r = invalid or p = invalid then return
    ' A denied or stale answer does nothing (default deny).
    if r.granted <> true or r.id <> p.id then return
    if p.action = "editSource"
        m.top.editSourceRequested = true
    else if p.action = "removeSource"
        m.top.removeSourceRequested = true
    end if
end sub

' Destructive action: confirm first, then the gate. With no dialog available it does nothing.
sub confirmRemove()
    dlg = CreateObject("roSGNode", "Dialog")
    if dlg = invalid then return
    dlg.title = AnaloUi_tr("profiles_remove_confirm")
    dlg.message = AnaloUi_tr("source_remove_message")
    dlg.buttons = [AnaloUi_tr("action_remove"), AnaloUi_tr("action_cancel")]
    dlg.observeFieldScoped("buttonSelected", "onConfirmButton")
    m.dialog = dlg
    m.top.getScene().dialog = dlg
end sub

sub onConfirmButton()
    dlg = m.dialog
    if dlg = invalid then return
    chosen = dlg.buttonSelected
    dlg.close = true
    m.dialog = invalid
    if chosen = 0 then requestGate("removeSource")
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
        m.top.backRequested = true
        return true
    end if
    return false
end function
