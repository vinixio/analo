sub init()
    m.tokens = AnaloUi_tokens()
    m.clip = m.top.findNode("clip")
    m.items = m.top.findNode("items")
    m.nodes = []
    m.index = 0
    m.offset = 0
    m.height = 72
    rebuild()
end sub

sub rebuild()
    if m.items = invalid then return
    m.items.removeChildrenIndex(m.items.getChildCount(), 0)
    m.nodes = []
    tabs = m.top.tabs
    if tabs = invalid then tabs = []
    x = 0
    for i = 0 to tabs.Count() - 1
        t = m.items.createChild("VodTab")
        t.text = tabs[i].text
        t.active = (i = m.top.activeIndex)
        t.id = "tab" + Str(i).Trim()
        t.observeField("activated", "onActivated")
        sz = t.measuredSize
        t.translation = [x, 0]
        m.nodes.Push({ node: t, x: x, width: sz[0] })
        x = x + sz[0] + m.tokens.spacing.m
        m.height = sz[1]
    end for
    margin = m.tokens.focus.ringWidth
    m.clip.clippingRect = [-margin, 0, m.top.width + 2 * margin, m.height + 8]
    m.offset = 0
    m.items.translation = [0, 0]
    m.index = m.top.activeIndex
    if m.index < 0 or m.index >= m.nodes.Count() then m.index = 0
end sub

' Focus the active tab (the screen calls this when focus enters the tab row).
sub focusActive()
    if m.nodes.Count() = 0 then return
    focusIndex(m.top.activeIndex)
end sub

sub focusIndex(idx as Integer)
    if idx < 0 or idx >= m.nodes.Count() then return
    m.index = idx
    b = m.nodes[idx]
    m.offset = AnaloUi_scrollOffset(b.x, b.width, m.top.width, m.offset, m.tokens.focus.ringWidth)
    m.items.translation = [m.offset, 0]
    b.node.setFocus(true)
end sub

sub onActivated(event as Object)
    m.top.selectedIndex = m.index
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if m.nodes.Count() = 0 then return false
    if key = "right"
        if m.index < m.nodes.Count() - 1 then focusIndex(m.index + 1)
        return true
    else if key = "left"
        if m.index > 0 then focusIndex(m.index - 1)
        return true
    else if key = "down"
        ' Commit the focused tab, then let the key bubble so the screen moves to the grid.
        if m.index <> m.top.activeIndex then m.top.selectedIndex = m.index
        return false
    end if
    return false
end function
