sub init()
    m.tokens = AnaloUi_tokens()
    m.ring = m.top.findNode("ring")
    m.gap = m.top.findNode("gap")
    m.outline = m.top.findNode("outline")
    m.fill = m.top.findNode("fill")
    m.labelRegular = m.top.findNode("labelRegular")
    m.labelBold = m.top.findNode("labelBold")
    m.underline = m.top.findNode("underline")
    m.top.observeField("focusedChild", "onFocusChange")
    relayout()
end sub

' Measures the text and sizes every layer from it, so large or long text never clips.
sub relayout()
    if m.labelRegular = invalid then return
    t = m.tokens
    bold = m.top.active or m.top.variant = "primary"
    m.labelBold.visible = bold
    m.labelRegular.visible = not bold
    m.label = m.labelRegular
    if bold then m.label = m.labelBold
    m.label.color = textColor()
    m.label.text = m.top.text
    r = m.label.boundingRect()
    tokens = t
    if m.top.minWidth > 0
        tokens = AnaloUi_tokens()
        tokens.button.minWidth = m.top.minWidth
    end if
    sz = AnaloUi_buttonSize(r.width, r.height, tokens)
    m.label.translation = [AnaloUi_centerX(sz.width, r.width), AnaloUi_centerX(sz.height, r.height)]
    paint(sz)
    m.top.measuredSize = [sz.width, sz.height]
end sub

function hasFocusNow() as Boolean
    return m.top.isInFocusChain()
end function

function textColor() as String
    c = m.tokens.colors
    if hasFocusNow() or m.top.variant = "primary" then return c.onAccent
    return c.textPrimary
end function

sub paint(sz as Object)
    t = m.tokens
    c = t.colors
    focused = hasFocusNow()
    f = AnaloUi_focusRects(sz.width, sz.height, t)
    place(m.ring, f.ring, c.focusRing)
    place(m.gap, f.gap, c.background)
    m.ring.visible = focused
    m.gap.visible = focused

    o = t.focus.outlineWidth
    m.outline.visible = (m.top.variant = "secondary") and not focused
    place(m.outline, { x: 0, y: 0, width: sz.width, height: sz.height }, c.outline)
    inner = { x: 0, y: 0, width: sz.width, height: sz.height }
    if m.outline.visible then inner = { x: o, y: o, width: sz.width - 2 * o, height: sz.height - 2 * o }

    if focused or m.top.variant = "primary"
        place(m.fill, inner, c.accent)
        m.fill.visible = true
    else if m.top.variant = "secondary"
        place(m.fill, inner, c.surfaceElevated)
        m.fill.visible = true
    else
        m.fill.visible = false
    end if

    m.underline.visible = m.top.active
    place(m.underline, { x: t.button.padX, y: sz.height - 8, width: sz.width - 2 * t.button.padX, height: 4 }, textColor())
end sub

sub place(node as Object, rect as Object, color as String)
    node.translation = [rect.x, rect.y]
    node.width = rect.width
    node.height = rect.height
    node.color = color
end sub

sub onFocusChange()
    relayout()
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if key = "OK"
        if press then m.top.activated = true
        return true
    end if
    return false
end function
