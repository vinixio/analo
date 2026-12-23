sub init()
    m.tokens = AnaloUi_tokens()
    m.bar = m.top.findNode("bar")
    m.wordmark = m.top.findNode("wordmark")
    m.clip = m.top.findNode("clip")
    m.items = m.top.findNode("items")
    m.buttons = []
    m.offset = 0
    m.viewX = 0
    m.viewWidth = 0
    m.top.observeField("focusedChild", "onFocusChange")
    rebuild()
end sub

sub rebuild()
    if m.items = invalid then return
    t = m.tokens
    c = t.colors
    m.bar.translation = [0, 0]
    m.bar.width = t.screen.width
    m.bar.height = t.topBar.height
    m.bar.color = c.surface

    m.wordmark.color = c.textPrimary
    m.wordmark.text = m.top.wordmarkText
    wr = m.wordmark.boundingRect()
    m.wordmark.translation = [t.safe.x, AnaloUi_centerX(t.topBar.height, wr.height)]

    ' Remove and re-create the destination buttons.
    m.items.removeChildrenIndex(m.items.getChildCount(), 0)
    m.buttons = []
    x = 0
    dest = m.top.destinations
    if dest = invalid then dest = []
    for each d in dest
        b = m.items.createChild("AnaloButton")
        b.variant = "tab"
        b.text = d.text
        b.active = (d.id = m.top.activeId)
        b.id = d.id
        b.observeField("activated", "onActivated")
        w = b.measuredSize[0]
        h = b.measuredSize[1]
        b.translation = [x, AnaloUi_centerX(t.topBar.height, h)]
        m.buttons.push({ node: b, x: x, width: w })
        x = x + w + t.topBar.gap
    end for

    m.viewX = t.safe.x + wr.width + t.spacing.xl
    m.viewWidth = t.safe.x + t.safe.width - m.viewX
    m.clip.translation = [m.viewX, 0]
    ' Local coordinates (Assumption, to verify on a device); the margin keeps the focus ring from being cut.
    margin = t.focus.ringWidth + t.focus.ringGap
    m.clip.clippingRect = [-margin, 0, m.viewWidth + 2 * margin, t.topBar.height]
    m.offset = 0
    m.items.translation = [0, 0]
end sub

' Focus entry: the active destination, else the first.
sub focusActive()
    if m.buttons.count() = 0 then return
    idx = 0
    for i = 0 to m.buttons.count() - 1
        if m.buttons[i].node.id = m.top.activeId then idx = i
    end for
    focusIndex(idx)
end sub

sub focusIndex(idx as Integer)
    m.index = idx
    b = m.buttons[idx]
    margin = m.tokens.focus.ringWidth + m.tokens.focus.ringGap
    m.offset = AnaloUi_scrollOffset(b.x, b.width, m.viewWidth, m.offset, margin)
    m.items.translation = [m.offset, 0]
    b.node.setFocus(true)
end sub

sub onFocusChange()
    ' Nothing to do: each button paints its own focus.
end sub

sub onActivated(event as Object)
    m.top.selectedId = event.getRoSGNode().id
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if m.buttons.count() = 0 then return false
    idx = 0
    if m.index <> invalid then idx = m.index
    if key = "right"
        if idx < m.buttons.count() - 1 then focusIndex(idx + 1)
        return true
    else if key = "left"
        if idx > 0 then focusIndex(idx - 1)
        return true
    end if
    ' up, down, OK and BACK bubble to the screen (OK is handled by the focused button).
    return false
end function
