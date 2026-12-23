sub init()
    m.tokens = AnaloUi_tokens()
    m.ring = m.top.findNode("ring")
    m.tile = m.top.findNode("tile")
    m.tileTitle = m.top.findNode("tileTitle")
    m.poster = m.top.findNode("poster")
    m.caption = m.top.findNode("caption")
    c = m.tokens.colors
    ' Poster area 200x300 (2:3), caption 40 high below it.
    m.ring.translation = [-6, -6]
    m.ring.width = 212
    m.ring.height = 312
    m.ring.color = c.focusRing
    m.tile.width = 200
    m.tile.height = 300
    m.tile.color = c.surfaceElevated
    m.tileTitle.translation = [12, 12]
    m.tileTitle.width = 176
    m.tileTitle.height = 276
    m.tileTitle.color = c.textPrimary
    m.poster.width = 200
    m.poster.height = 300
    m.caption.translation = [0, 312]
    m.caption.width = 200
    m.caption.color = c.textSecondary
end sub

sub onContent()
    c = m.top.itemContent
    if c = invalid then return
    m.caption.text = c.title
    uri = c.hdPosterUrl
    if uri <> invalid and uri <> ""
        m.poster.uri = uri
        m.poster.visible = true
        m.tileTitle.visible = false
    else
        ' Placeholder: a title tile, so an item without artwork is still recognizable.
        m.poster.uri = ""
        m.poster.visible = false
        m.tileTitle.text = c.title
        m.tileTitle.visible = true
    end if
end sub

sub onFocus()
    focused = m.top.itemHasFocus
    m.ring.visible = focused
    c = m.tokens.colors
    if focused
        m.caption.color = c.textPrimary
    else
        m.caption.color = c.textSecondary
    end if
end sub
