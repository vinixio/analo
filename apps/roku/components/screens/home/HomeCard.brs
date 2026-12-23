sub init()
    m.tokens = AnaloUi_tokens()
    m.ring = m.top.findNode("ring")
    m.gap = m.top.findNode("gap")
    m.placeholder = m.top.findNode("placeholder")
    m.poster = m.top.findNode("poster")
    m.barTrack = m.top.findNode("barTrack")
    m.barFill = m.top.findNode("barFill")
    m.title = m.top.findNode("title")
    refresh()
end sub

sub refresh()
    if m.title = invalid then return
    t = m.tokens
    c = t.colors
    w = m.top.cardWidth
    h = m.top.posterHeight
    data = m.top.card
    if data = invalid then data = {}

    f = AnaloUi_focusRects(w, h, t)
    place(m.ring, f.ring, c.focusRing)
    place(m.gap, f.gap, c.background)
    m.ring.visible = m.top.focused
    m.gap.visible = m.top.focused

    place(m.placeholder, { x: 0, y: 0, width: w, height: h }, c.surfaceElevated)

    ' Lazy image: the uri is set only inside the window, and cleared when the card leaves it, so a long shelf does
    ' not keep many bitmaps alive.
    m.poster.width = w
    m.poster.height = h
    if m.top.loadImage and data.posterUrl <> invalid and data.posterUrl <> ""
        if m.poster.uri <> data.posterUrl then m.poster.uri = data.posterUrl
        m.poster.visible = true
    else
        m.poster.uri = ""
        m.poster.visible = false
    end if

    percent = -1
    if data.percent <> invalid then percent = data.percent
    barH = 8
    m.barTrack.visible = percent >= 0
    m.barFill.visible = percent > 0
    place(m.barTrack, { x: 0, y: h - barH, width: w, height: barH }, c.outline)
    place(m.barFill, { x: 0, y: h - barH, width: w * percent / 100, height: barH }, c.accent)

    m.title.width = w
    m.title.translation = [0, h + t.spacing.xs]
    m.title.color = c.textPrimary
    if not m.top.focused then m.title.color = c.textSecondary
    if data.title <> invalid then m.title.text = data.title else m.title.text = ""
end sub

sub place(node as Object, rect as Object, color as String)
    node.translation = [rect.x, rect.y]
    node.width = rect.width
    node.height = rect.height
    node.color = color
end sub
