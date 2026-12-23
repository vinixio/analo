' Cap on items materialized per category tab. Each item is a ContentNode; MarkupGrid creates cells only for the visible
' rows, but the node list itself costs memory on low-end devices. The cap is a guess to tune on a device.
function VodBrowse_maxItems() as Integer
    return 600
end function

sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    m.title = m.top.findNode("title")
    m.tabs = m.top.findNode("tabs")
    m.grid = m.top.findNode("grid")
    m.empty = m.top.findNode("empty")
    m.backButton = m.top.findNode("backButton")
    m.visible = []
    m.categoryIndex = 0
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    bg.color = t.colors.background
    m.title.color = t.colors.textPrimary
    m.title.translation = [t.safe.x, t.safe.y]
    m.tabs.translation = [t.safe.x, 140]
    m.tabs.width = t.safe.width
    m.grid.translation = [t.safe.x, 240]
    m.empty.translation = [t.safe.x, 240]
    m.empty.width = 1200
    m.empty.color = t.colors.textSecondary
    m.backButton.translation = [t.safe.x, 400]
    m.backButton.observeField("activated", "onBackButton")
    m.tabs.observeField("selectedIndex", "onTabSelected")
    m.grid.observeField("itemSelected", "onGridSelected")
    m.top.observeField("focusedChild", "onFocusIn")
    rebuild()
end sub

sub rebuild()
    if m.tabs = invalid then return
    isSeries = (m.top.kind = "series")
    if isSeries
        m.title.text = AnaloUi_tr("series_title")
    else
        m.title.text = AnaloUi_tr("movies_title")
    end if
    m.visible = AnaloVod_visibleCategories(m.top.categories)
    if m.visible.Count() = 0
        m.tabs.visible = false
        m.grid.visible = false
        if isSeries
            m.empty.text = AnaloUi_tr("series_empty")
        else
            m.empty.text = AnaloUi_tr("movies_empty")
        end if
        m.empty.visible = true
        m.backButton.text = AnaloUi_tr("action_back")
        m.backButton.visible = true
        return
    end if
    m.empty.visible = false
    m.backButton.visible = false
    m.tabs.visible = true
    m.grid.visible = true
    tabs = []
    for each c in m.visible
        tabs.Push({ id: c.id, text: c.name })
    end for
    if m.categoryIndex >= m.visible.Count() then m.categoryIndex = 0
    m.tabs.tabs = tabs
    m.tabs.activeIndex = m.categoryIndex
    showCategory(m.categoryIndex)
end sub

' Builds the grid content for one category (capped). Only the active category has nodes.
sub showCategory(index as Integer)
    m.categoryIndex = index
    page = AnaloVod_pageItems(m.visible[index], VodBrowse_maxItems())
    root = CreateObject("roSGNode", "ContentNode")
    for each it in page.items
        n = root.createChild("ContentNode")
        n.id = it.id
        n.title = AnaloVod_itemLabel(it)
        art = it.artwork
        if art <> invalid and art <> "" then n.hdPosterUrl = art
    end for
    m.grid.content = root
    m.grid.jumpToItem = 0
end sub

sub onTabSelected()
    idx = m.tabs.selectedIndex
    if idx < 0 or idx >= m.visible.Count() then return
    if idx = m.categoryIndex then return
    showCategory(idx)
    m.tabs.activeIndex = idx
end sub

sub onGridSelected()
    idx = m.grid.itemSelected
    cat = m.visible[m.categoryIndex]
    if idx < 0 or idx >= cat.items.Count() then return
    profileId = ""
    if m.top.profile <> invalid and m.top.profile.id <> invalid then profileId = m.top.profile.id
    ' The item sent back is the caller's own record; the grid only holds the display copy.
    m.top.itemSelected = { item: cat.items[idx], categoryId: cat.id, profileId: profileId }
end sub

sub restoreFocus()
    if m.visible = invalid or m.visible.Count() = 0 then return
    loc = AnaloVod_locateItem(m.visible, m.top.focusItemId)
    if loc = invalid then return
    if loc.categoryIndex <> m.categoryIndex
        showCategory(loc.categoryIndex)
        m.tabs.activeIndex = loc.categoryIndex
    end if
    m.grid.jumpToItem = loc.itemIndex
end sub

sub onBackButton()
    m.top.backRequested = true
end sub

' Focus entering the screen from outside: the grid (or Back in the empty state).
sub onFocusIn()
    if not m.top.hasFocus() then return
    focusDefault()
end sub

sub focusDefault()
    if m.visible.Count() = 0
        m.backButton.setFocus(true)
    else
        m.grid.setFocus(true)
    end if
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "back"
        m.top.backRequested = true
        return true
    end if
    if m.visible.Count() = 0 then return false
    if key = "up" and m.grid.isInFocusChain()
        ' The grid passes UP on to us only at its first row.
        m.tabs.callFunc("focusActive")
        return true
    else if key = "down" and m.tabs.isInFocusChain()
        m.grid.setFocus(true)
        return true
    end if
    return false
end function
