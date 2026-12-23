sub init()
    m.tokens = AnaloUi_tokens()
    m.scrim = m.top.findNode("scrim")
    m.bar = m.top.findNode("bar")
    m.wordmark = m.top.findNode("wordmark")
    m.row1 = m.top.findNode("row1")
    m.row2 = m.top.findNode("row2")
    m.rows = []
    m.r = 0
    m.c = 0
end sub

sub onOpen()
    if not m.top.open then return
    rebuild()
end sub

function defaultDestinations() as object
    list = [
        { id: "movies", text: AnaloUi_tr("menu_movies") }
        { id: "series", text: AnaloUi_tr("menu_series") }
        { id: "guide", text: AnaloUi_tr("nav_guide") }
        { id: "live", text: AnaloUi_tr("nav_live_tv") }
    ]
    if m.top.showSettings then list.push({ id: "settings", text: AnaloUi_tr("nav_settings") })
    return list
end function

function actionItems() as object
    list = []
    if m.top.favoriteState = "add" then list.push({ id: "favorite", text: AnaloUi_tr("favorite_channel_add") })
    if m.top.favoriteState = "remove" then list.push({ id: "favorite", text: AnaloUi_tr("favorite_channel_remove") })
    list.push({ id: "dial", text: AnaloUi_tr("menu_go_to_channel") })
    name = AnaloUi_tr("menu_profiles")
    if m.top.profileName <> "" then name = name + ": " + m.top.profileName
    list.push({ id: "profiles", text: name })
    return list
end function

sub fillRow(group as object, items as object, y as float)
    t = m.tokens
    group.removeChildrenIndex(group.getChildCount(), 0)
    row = []
    x = 0
    for each item in items
        b = group.createChild("AnaloButton")
        b.variant = "tab"
        b.text = item.text
        b.id = item.id
        b.observeField("activated", "onActivated")
        w = b.measuredSize[0]
        b.translation = [x, 0]
        row.push(b)
        x = x + w + t.topBar.gap
    end for
    group.translation = [t.safe.x, y]
    m.rows.push(row)
end sub

sub rebuild()
    t = m.tokens
    c = t.colors
    m.scrim.translation = [0, 0]
    m.scrim.width = t.screen.width
    m.scrim.height = t.screen.height
    m.scrim.color = "0x0B111BB3"
    m.bar.translation = [0, t.safe.y - t.spacing.s]
    m.bar.width = t.screen.width
    m.bar.height = t.topBar.height * 2 + t.spacing.m
    m.bar.color = "0x0E1117B8"
    m.wordmark.color = c.textPrimary
    m.wordmark.text = AnaloUi_tr("brand_wordmark")
    m.wordmark.translation = [t.safe.x, t.safe.y]
    m.rows = []
    dest = m.top.destinations
    if dest = invalid or dest.count() = 0 then dest = defaultDestinations()
    y1 = t.safe.y + 64
    fillRow(m.row1, dest, y1)
    fillRow(m.row2, actionItems(), y1 + t.button.minHeight + t.spacing.s)
    ' Focus starts on Live TV (returns to the picture), else the first item.
    m.r = 0
    m.c = 0
    for i = 0 to m.rows[0].count() - 1
        if m.rows[0][i].id = "live" then m.c = i
    end for
    focusCell()
end sub

sub focusCell()
    row = m.rows[m.r]
    if m.c > row.count() - 1 then m.c = row.count() - 1
    row[m.c].setFocus(true)
end sub

sub onActivated(event as object)
    m.top.activated = { id: event.getRoSGNode().id }
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if key = "back" then return false
    if key = "options" then return press
    if m.rows.count() = 0 then return false
    if not press then return true
    if key = "right"
        if m.c < m.rows[m.r].count() - 1 then m.c = m.c + 1
    else if key = "left"
        if m.c > 0 then m.c = m.c - 1
    else if key = "down"
        if m.r < m.rows.count() - 1 then m.r = m.r + 1
    else if key = "up"
        if m.r > 0 then m.r = m.r - 1
    else
        return false
    end if
    focusCell()
    return true
end function
