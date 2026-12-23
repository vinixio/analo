sub init()
    m.tokens = AnaloUi_tokens()
    m.labelRegular = m.top.findNode("labelRegular")
    m.labelBold = m.top.findNode("labelBold")
    m.underline = m.top.findNode("underline")
    m.top.observeField("focusedChild", "relayout")
    relayout()
end sub

sub relayout()
    if m.labelRegular = invalid then return
    c = m.tokens.colors
    focused = m.top.isInFocusChain()
    bold = m.top.active or focused
    m.labelBold.visible = bold
    m.labelRegular.visible = not bold
    label = m.labelRegular
    if bold then label = m.labelBold
    label.text = m.top.text
    label.color = c.textSecondary
    if bold then label.color = c.textPrimary
    r = label.boundingRect()
    padX = m.tokens.spacing.s
    h = r.height
    if h < 48 then h = 48
    label.translation = [padX, 8]
    w = r.width + 2 * padX
    if w < 96 then w = 96
    ' Focus underline: 6 px Ivory. Current tab without focus: 3 px muted. Both sit under the text.
    m.underline.visible = focused or m.top.active
    thickness = 3
    color = c.textSecondary
    if focused
        thickness = 6
        color = c.focusRing
    end if
    m.underline.translation = [padX, h + 12]
    m.underline.width = w - 2 * padX
    m.underline.height = thickness
    m.underline.color = color
    m.top.measuredSize = [w, h + 24]
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if key = "OK"
        if press then m.top.activated = true
        return true
    end if
    return false
end function
