sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    m.cols = 5
    m.tileW = 240
    m.tileH = 330
    m.index = 0
    m.initialPlaced = false
    m.manageIndex = -1
    m.items = []
    m.tileNodes = []
    m.bg = m.top.findNode("background")
    m.bg.width = t.screen.width
    m.bg.height = t.screen.height
    m.bg.color = t.colors.background
    m.title = m.top.findNode("title")
    m.title.width = t.safe.width
    m.title.translation = [t.safe.x, t.safe.y + 24]
    m.title.color = t.colors.textPrimary
    m.title.text = AnaloUi_tr("roku_profiles_whos_watching")
    m.tiles = m.top.findNode("tiles")
    m.manageRing = m.top.findNode("manageRing")
    m.manageFill = m.top.findNode("manageFill")
    m.manageLabel = m.top.findNode("manageLabel")
    m.top.observeField("focusedChild", "paint")
    rebuild()
end sub

sub rebuild()
    if m.tiles = invalid then return
    while m.tiles.getChildCount() > 0
        m.tiles.removeChildIndex(0)
    end while
    m.tileNodes = []
    profiles = m.top.profiles
    if profiles = invalid then profiles = []
    m.items = Analo_Picker_tiles(profiles, m.top.managing)
    t = m.tokens
    c = t.colors
    gap = t.spacing.l
    rows = Int((m.items.Count() + m.cols - 1) / m.cols)
    perRow = m.cols
    if m.items.Count() < perRow then perRow = m.items.Count()
    if perRow < 1 then perRow = 1
    rowW = perRow * m.tileW + (perRow - 1) * gap
    left = t.safe.x + (t.safe.width - rowW) / 2
    top = 240
    for i = 0 to m.items.Count() - 1
        it = m.items[i]
        x = left + (i mod m.cols) * (m.tileW + gap)
        y = top + Int(i / m.cols) * (m.tileH + gap)
        node = createObject("roSGNode", "Group")
        node.translation = [x, y]
        ring = createObject("roSGNode", "Rectangle")
        ring.width = 208 : ring.height = 208 : ring.translation = [8, -8]
        ring.color = c.focusRing
        ring.visible = false
        avatar = createObject("roSGNode", "Rectangle")
        avatar.width = 192 : avatar.height = 192 : avatar.translation = [16, 0]
        initial = createObject("roSGNode", "Label")
        initial.width = 192 : initial.height = 192 : initial.translation = [16, 40]
        initial.horizAlign = "center"
        initial.color = c.textPrimary
        name = createObject("roSGNode", "Label")
        name.width = m.tileW : name.translation = [0, 216]
        name.horizAlign = "center"
        name.color = c.textSecondary
        tag = createObject("roSGNode", "Label")
        tag.width = m.tileW : tag.translation = [0, 266]
        tag.horizAlign = "center"
        tag.color = c.textMuted
        if it.kind = "profile"
            p = it.profile
            avatar.color = Analo_Avatar_color(p.avatar)
            initial.text = Analo_Avatar_initial(p.name)
            name.text = p.name
            tags = []
            ' Role and lock are text, so state never depends on color alone (Android ProfileTile).
            if p.role <> "Standard" then tags.Push(AnaloUi_tr(Analo_Profiles_roleKey(p.role)))
            if m.top.pinSet and p.role = "Administrator" then tags.Push(AnaloUi_tr("profiles_pin_protected"))
            if p.id = m.top.activeId then tags.Push(Chr(9679))
            tag.text = tags.Join(" " + Chr(183) + " ")
        else
            avatar.color = c.surfaceElevated
            initial.text = "+"
            name.text = AnaloUi_tr("profiles_add_tile")
        end if
        node.appendChild(ring)
        node.appendChild(avatar)
        node.appendChild(initial)
        node.appendChild(name)
        node.appendChild(tag)
        m.tiles.appendChild(node)
        m.tileNodes.Push({ node: node, ring: ring, name: name })
    end for
    m.manageIndex = -1
    if m.top.canManage then m.manageIndex = m.items.Count()
    if m.index >= m.items.Count() + 1 then m.index = 0
    if m.index = 0 and not m.initialPlaced
        m.index = Analo_Picker_initialIndex(profiles, m.top.activeId)
    end if
    m.initialPlaced = true
    layoutManage(top + rows * (m.tileH + gap))
    paint()
end sub

sub layoutManage(y as Float)
    t = m.tokens
    w = 480
    x = (t.screen.width - w) / 2
    m.manageRing.translation = [x - 8, y - 8]
    m.manageRing.width = w + 16 : m.manageRing.height = 104
    m.manageFill.translation = [x, y]
    m.manageFill.width = w : m.manageFill.height = 88
    m.manageLabel.translation = [x, y + 20]
    m.manageLabel.width = w
    key = "profiles_manage_button"
    if m.top.managing then key = "profiles_done"
    m.manageLabel.text = AnaloUi_tr(key)
    show = m.top.canManage
    m.manageFill.visible = show
    m.manageLabel.visible = show
end sub

sub paint()
    if m.tileNodes = invalid then return
    c = m.tokens.colors
    for i = 0 to m.tileNodes.Count() - 1
        focused = (i = m.index)
        m.tileNodes[i].ring.visible = focused
        if focused then m.tileNodes[i].name.color = c.textPrimary else m.tileNodes[i].name.color = c.textSecondary
    end for
    onManage = (m.index = m.manageIndex)
    m.manageRing.visible = onManage and m.top.canManage
    m.manageRing.color = c.focusRing
    if onManage
        m.manageFill.color = c.accent
        m.manageLabel.color = c.onAccent
    else
        m.manageFill.color = c.surfaceElevated
        m.manageLabel.color = c.textPrimary
    end if
end sub

function handleKey(key as String) as Boolean
    return onKeyEvent(key, true)
end function

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "back"
        ' The startup picker blocks BACK; otherwise it asks the root scene to leave.
        if not m.top.blockBack then m.top.backRequested = true
        return true
    end if
    total = m.items.Count()
    if key = "OK"
        if m.index = m.manageIndex
            m.top.manageToggled = true
        else if m.index < total
            it = m.items[m.index]
            if it.kind = "add"
                m.top.addRequested = true
            else if m.top.managing
                m.top.editRequested = it.profile.id
            else
                m.top.profileSelected = it.profile.id
            end if
        end if
        return true
    end if
    if key = "up" or key = "down" or key = "left" or key = "right"
        if m.manageIndex >= 0 and m.index = m.manageIndex
            if key = "up" then m.index = total - 1
        else if key = "down" and m.manageIndex >= 0 and Int(m.index / m.cols) >= Int((total - 1) / m.cols)
            m.index = m.manageIndex
        else
            m.index = Analo_Grid_move(m.index, key, total, m.cols)
        end if
        paint()
        return true
    end if
    return false
end function
