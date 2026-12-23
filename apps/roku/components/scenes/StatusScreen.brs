sub init()
    t = AnaloUi_tokens()
    m.top.findNode("background").width = t.screen.width
    m.top.findNode("background").height = t.screen.height
    m.top.findNode("background").color = t.colors.background
    m.top.findNode("column").translation = [t.safe.x + t.safe.width / 2, t.safe.y + t.safe.height / 2]
    m.titleLabel = m.top.findNode("titleLabel")
    m.messageLabel = m.top.findNode("messageLabel")
    m.action = m.top.findNode("action")
    m.titleLabel.width = t.safe.width
    m.messageLabel.width = t.safe.width
    m.titleLabel.color = t.colors.textPrimary
    m.messageLabel.color = t.colors.textSecondary
    m.action.minWidth = 480
    m.action.observeField("activated", "onAction")
    refresh()
end sub

sub refresh()
    if m.action = invalid then return
    m.titleLabel.text = m.top.title
    m.messageLabel.text = m.top.message
    m.titleLabel.visible = m.top.title <> ""
    m.messageLabel.visible = m.top.message <> ""
    m.action.text = m.top.actionText
    m.action.visible = m.top.actionText <> ""
end sub

sub activate()
    if m.top.actionText <> "" then m.action.setFocus(true) else m.top.setFocus(true)
end sub

sub onAction()
    m.top.actionRequested = true
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return key = "back"
    return handleKey(key)
end function

' BACK is reported to the host (it owns the navigation stack); OK on the focused action is the button's own business.
function handleKey(key as String) as Boolean
    if key = "back" then
        m.top.backRequested = true
        return true
    end if
    if key = "OK" and m.top.actionText <> "" then
        m.top.actionRequested = true
        return true
    end if
    return false
end function
