sub init()
    m.tokens = AnaloUi_tokens()
    m.confirm = m.top.findNode("confirm")
    m.cancel = m.top.findNode("cancel")
    m.confirm.observeField("activated", "onConfirm")
    m.cancel.observeField("activated", "onCancel")
end sub

sub onOpen()
    if not m.top.open then return
    t = m.tokens
    c = t.colors
    scrim = m.top.findNode("scrim")
    scrim.width = t.screen.width
    scrim.height = t.screen.height
    scrim.color = "0x0B111BCC"
    panelW = 960
    panelH = 420
    x = (t.screen.width - panelW) / 2
    y = (t.screen.height - panelH) / 2
    panel = m.top.findNode("panel")
    panel.translation = [x, y]
    panel.width = panelW
    panel.height = panelH
    panel.color = c.surfaceElevated
    title = m.top.findNode("title")
    title.color = c.textPrimary
    title.text = AnaloUi_tr("exit_dialog_title")
    title.width = panelW - 2 * t.spacing.l
    title.translation = [x + t.spacing.l, y + t.spacing.xl]
    m.confirm.text = AnaloUi_tr("exit_dialog_confirm")
    m.cancel.text = AnaloUi_tr("action_cancel")
    gap = t.spacing.l
    cw = m.confirm.measuredSize[0]
    kw = m.cancel.measuredSize[0]
    startX = x + (panelW - (cw + gap + kw)) / 2
    by = y + panelH - t.button.minHeight - t.spacing.xl
    m.confirm.translation = [startX, by]
    m.cancel.translation = [startX + cw + gap, by]
    m.confirm.setFocus(true)
end sub

sub onConfirm()
    m.top.choice = "confirm"
end sub

sub onCancel()
    m.top.choice = "cancel"
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if key = "back" then return false
    if not press then return true
    if key = "right" then m.cancel.setFocus(true)
    if key = "left" then m.confirm.setFocus(true)
    return true
end function
