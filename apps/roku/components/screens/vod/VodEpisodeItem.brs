sub init()
    m.tokens = AnaloUi_tokens()
    c = m.tokens.colors
    m.ring = m.top.findNode("ring")
    m.bg = m.top.findNode("bg")
    m.line = m.top.findNode("line")
    m.track = m.top.findNode("track")
    m.fill = m.top.findNode("fill")
    m.ring.translation = [-4, -4]
    m.ring.width = 1208
    m.ring.height = 72
    m.ring.color = c.focusRing
    m.bg.width = 1200
    m.bg.height = 64
    m.bg.color = c.surfaceElevated
    m.line.translation = [20, 12]
    m.line.width = 1160
    m.line.color = c.textPrimary
    m.track.translation = [20, 56]
    m.track.width = 1160
    m.track.height = 4
    m.track.color = c.outline
    m.fill.translation = [20, 56]
    m.fill.height = 4
    m.fill.color = c.accent
end sub

sub onContent()
    c = m.top.itemContent
    if c = invalid then return
    m.line.text = c.title
    length = c.length
    start = c.playStart
    shown = false
    if length <> invalid and start <> invalid
        if length > 0 and start > 0
            f = start / length
            if f > 1 then f = 1
            m.fill.width = 1160 * f
            shown = true
        end if
    end if
    m.track.visible = shown
    m.fill.visible = shown
end sub

sub onFocus()
    m.ring.visible = m.top.itemHasFocus
end sub
