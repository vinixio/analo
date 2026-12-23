sub init()
    t = AnaloUi_tokens()
    m.tokens = t
    m.top.findNode("background").width = t.screen.width
    m.top.findNode("background").height = t.screen.height
    m.top.findNode("background").color = t.colors.background
    m.top.findNode("column").translation = [t.safe.x + t.safe.width / 2, t.safe.y + t.safe.height / 2]
    m.title = m.top.findNode("title")
    m.body = m.top.findNode("body")
    m.open = m.top.findNode("open")
    m.title.width = t.safe.width
    m.body.width = t.safe.width
    m.title.color = t.colors.textPrimary
    m.body.color = t.colors.textSecondary
    m.open.observeField("activated", "onOpen")
    refresh()
end sub

' Administrator: title, body and the Open Settings button. Anyone else: only the neutral restricted message
' (Android state_restricted_empty), no body and no button, so nothing hints at how the app is configured.
sub refresh()
    if m.open = invalid then return
    admin = m.top.isAdministrator
    if admin
        m.title.text = AnaloUi_tr("no_source_title")
        m.body.text = AnaloUi_tr("no_source_body")
        m.open.text = AnaloUi_tr("no_source_open_settings")
        m.open.minWidth = 480
    else
        m.title.text = AnaloUi_tr("state_restricted_empty")
        m.body.text = ""
    end if
    m.body.visible = admin
    m.open.visible = admin
    if admin
        m.open.setFocus(true)
    else
        m.top.setFocus(true)
    end if
end sub

sub onOpen()
    if m.top.isAdministrator then m.top.openSettings = true
end sub

' BACK is not handled here; the host decides (ADR 013). Nothing else is handled by the restricted view.
function onKeyEvent(key as String, press as Boolean) as Boolean
    return false
end function
