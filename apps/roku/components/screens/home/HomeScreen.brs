' Home screen. Pure decisions live in source/home/HomeLogic.brs; this file only lays out nodes and moves focus.
' Not verified on a device: focus feel, scrolling, clipping and image loading. See apps/roku/README.md (Home).

sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    m.cardWidth = 192
    m.posterHeight = 288
    m.cardGap = 24
    m.cardHeight = m.posterHeight + t.spacing.xs + 44
    m.shelfTitleHeight = 72
    m.shelfGap = 40
    m.shelves = []
    m.removed = CreateObject("roAssociativeArray")
    m.removed.setModeCaseSensitive()
    m.row = -1
    m.scrollY = 0
    m.visibleCards = Int((t.safe.width + m.cardGap) / (m.cardWidth + m.cardGap))

    m.background = m.top.findNode("background")
    m.background.width = t.screen.width
    m.background.height = t.screen.height
    m.background.color = t.colors.background
    m.viewport = m.top.findNode("viewport")
    m.viewport.translation = [0, t.topBar.height]
    m.viewHeight = t.screen.height - t.topBar.height - t.safe.y
    m.viewport.clippingRect = [0, 0, t.screen.width, m.viewHeight]
    m.content = m.top.findNode("content")

    m.topBar = m.top.findNode("topBar")
    m.topBar.wordmarkText = AnaloUi_tr("brand_wordmark")
    m.topBar.destinations = [
        { id: "live", text: AnaloUi_tr("nav_live_tv") }
        { id: "movies", text: AnaloUi_tr("menu_movies") }
        { id: "series", text: AnaloUi_tr("menu_series") }
    ]
    m.topBar.observeField("selectedId", "onTopBarSelected")

    m.timer = m.top.findNode("refreshTimer")
    m.timer.observeField("fire", "refreshNow")
end sub

sub scheduleRefresh()
    if m.timer = invalid then return
    m.timer.control = "stop"
    m.timer.control = "start"
end sub

' Public: rebuilds the shelves from the current field values.
sub refreshNow()
    if m.timer <> invalid then m.timer.control = "stop"
    progress = m.top.progress
    if progress = invalid then progress = []
    ' Records removed in this session stay hidden even if the parent has not persisted or re-sent them yet.
    local = []
    for each p in progress
        if m.removed.doesExist(p.contentId) then local.push(Analo_Home_hideRecord(p)) else local.push(p)
    end for
    model = Analo_Home_buildModel({
        profile: m.top.profile
        policy: m.top.policy
        progress: local
        favorites: m.top.favorites
        catalog: m.top.catalog
    })
    build(model)
end sub

sub build(model as Object)
    t = m.tokens
    previous = m.shelves
    m.shelves = []
    y = t.spacing.m
    margin = t.focus.ringWidth + t.focus.ringGap
    for each shelf in model.shelves
        n = shelf.id
        group = m.top.findNode("shelf_" + n)
        group.translation = [t.safe.x, y]
        title = m.top.findNode(n + "_title")
        title.width = t.safe.width
        title.translation = [0, 0]
        title.text = AnaloUi_tr(shelf.titleKey)
        title.color = t.colors.textPrimary
        hint = m.top.findNode(n + "_hint")
        hint.visible = false
        empty = m.top.findNode(n + "_empty")
        clip = m.top.findNode(n + "_clip")
        strip = m.top.findNode(n + "_strip")
        strip.removeChildrenIndex(strip.getChildCount(), 0)

        view = { id: n, group: group, strip: strip, hint: invalid, data: shelf.cards, col: 0, offset: 0, top: y, height: 0, nodes: [] }
        for each old in previous
            if old.id = n and old.col < shelf.cards.count() then view.col = old.col
        end for
        if shelf.cards.count() = 0
            clip.visible = false
            empty.visible = true
            empty.translation = [0, m.shelfTitleHeight]
            empty.width = t.safe.width
            empty.text = AnaloUi_tr(shelf.emptyKey)
            empty.color = t.colors.textSecondary
            view.height = m.shelfTitleHeight + 56
        else
            empty.visible = false
            clip.visible = true
            clip.translation = [0, m.shelfTitleHeight]
            clip.clippingRect = [-margin, -margin, t.safe.width + 2 * margin, m.cardHeight + 2 * margin]
            if n = "continue"
                ' Short press on the remote's * key (never a long press, INTERACTION.md section 5).
                hint.width = t.safe.width
                hint.translation = [0, 12]
                hint.text = "* " + AnaloUi_tr("detail_remove_continue")
                hint.color = t.colors.textSecondary
                view.hint = hint
            end if
            x = 0
            for each c in shelf.cards
                node = strip.createChild("HomeCard")
                node.translation = [x, 0]
                node.cardWidth = m.cardWidth
                node.posterHeight = m.posterHeight
                node.card = { title: c.item.title, posterUrl: c.item.posterUrl, percent: cardPercent(n, c) }
                view.nodes.push(node)
                x = x + m.cardWidth + m.cardGap
            end for
            view.height = m.shelfTitleHeight + m.cardHeight
        end if
        m.shelves.push(view)
        y = y + view.height + m.shelfGap
    end for
    m.contentHeight = y

    ' Keep the focus row valid: a shelf that lost its last card cannot hold focus.
    if m.row >= m.shelves.count() or (m.row >= 0 and m.shelves[m.row].data.count() = 0) then m.row = firstFocusableShelf()
    for each view in m.shelves
        positionRow(view)
    end for
    paintFocus()
    if m.top.isInFocusChain() then applyFocus()
end sub

function cardPercent(shelfId as String, c as Object) as Integer
    if shelfId = "continue" then return c.percent
    return -1
end function

' ---- focus --------------------------------------------------------------------------------------------------------

sub onActive()
    if not m.top.active then return
    if m.shelves.count() = 0 then refreshNow()
    m.row = firstFocusableShelf()
    applyFocus()
    paintFocus()
end sub

function firstFocusableShelf() as Integer
    for i = 0 to m.shelves.count() - 1
        if m.shelves[i].data.count() > 0 then return i
    end for
    return -1
end function

function nextShelf(start as Integer, dir as Integer) as Integer
    i = start + dir
    while i >= 0 and i < m.shelves.count()
        if m.shelves[i].data.count() > 0 then return i
        i = i + dir
    end while
    return -2
end function

sub applyFocus()
    if m.row < 0
        m.topBar.callFunc("focusActive")
        m.topBar.setFocus(true)
    else
        m.top.setFocus(true)
    end if
end sub

sub paintFocus()
    for i = 0 to m.shelves.count() - 1
        view = m.shelves[i]
        for c = 0 to view.nodes.count() - 1
            view.nodes[c].focused = (i = m.row and c = view.col)
        end for
        if view.hint <> invalid then view.hint.visible = (i = m.row)
        updateImages(view, (i = m.row))
    end for
    if m.row >= 0 then scrollToRow(m.shelves[m.row])
end sub

' Lazy images: only the cards of the window around the focused card (or the first screenful when the row is not
' focused) request their poster.
sub updateImages(view as Object, focusedRow as Boolean)
    focusAt = 0
    if focusedRow then focusAt = view.col
    win = Analo_Home_imageWindow(focusAt, m.visibleCards, view.nodes.count())
    for c = 0 to view.nodes.count() - 1
        view.nodes[c].loadImage = (c >= win.first and c <= win.last)
    end for
end sub

sub positionRow(view as Object)
    if view.strip = invalid then return
    margin = m.tokens.focus.ringWidth + m.tokens.focus.ringGap
    x = view.col * (m.cardWidth + m.cardGap)
    view.offset = AnaloUi_scrollOffset(x, m.cardWidth, m.tokens.safe.width, view.offset, margin)
    view.strip.translation = [view.offset, 0]
end sub

sub scrollToRow(view as Object)
    margin = m.tokens.focus.ringWidth + m.tokens.focus.ringGap
    m.scrollY = AnaloUi_scrollOffset(view.top, view.height, m.viewHeight, m.scrollY, margin)
    m.content.translation = [0, m.scrollY]
end sub

function focusedCard() as Dynamic
    if m.row < 0 or m.row >= m.shelves.count() then return invalid
    view = m.shelves[m.row]
    if view.col < 0 or view.col >= view.data.count() then return invalid
    return view.data[view.col]
end function

' ---- signals ------------------------------------------------------------------------------------------------------

sub onTopBarSelected()
    id = m.topBar.selectedId
    if id = "live" or id = "movies" or id = "series" then
        m.top.navigate = id
        return
    end if
    for each d in m.top.extraDestinations
        if d.id = id then m.top.navigate = id
    end for
end sub

sub onExtraDestinations()
    if m.topBar = invalid then return
    list = [
        { id: "live", text: AnaloUi_tr("nav_live_tv") }
        { id: "movies", text: AnaloUi_tr("menu_movies") }
        { id: "series", text: AnaloUi_tr("menu_series") }
    ]
    for each d in m.top.extraDestinations
        list.Push({ id: d.id, text: d.text })
    end for
    m.topBar.destinations = list
end sub

sub removeFocused()
    if m.row < 0 then return
    view = m.shelves[m.row]
    if view.id <> "continue" then return
    card = focusedCard()
    if card = invalid then return
    m.removed[card.progress.contentId] = true
    m.top.removeRequested = card.progress.contentId
    refreshNow()
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    return handleKey(key)
end function

function handleKey(key as String) as Boolean
    if m.row < 0
        ' The top bar handles LEFT/RIGHT/OK itself; DOWN comes up here.
        if key = "down"
            target = firstFocusableShelf()
            if target >= 0
                m.row = target
                applyFocus()
                paintFocus()
            end if
            return true
        end if
        return false
    end if

    view = m.shelves[m.row]
    if key = "left"
        if view.col > 0
            view.col = view.col - 1
            positionRow(view)
            paintFocus()
        end if
        return true
    else if key = "right"
        if view.col < view.data.count() - 1
            view.col = view.col + 1
            positionRow(view)
            paintFocus()
        end if
        return true
    else if key = "up"
        target = nextShelf(m.row, -1)
        if target >= 0
            m.row = target
        else
            m.row = -1
        end if
        applyFocus()
        paintFocus()
        return true
    else if key = "down"
        target = nextShelf(m.row, 1)
        if target >= 0
            m.row = target
            applyFocus()
            paintFocus()
        end if
        return true
    else if key = "OK"
        card = focusedCard()
        if card <> invalid
            resumeMs = 0
            if card.resumeMs <> invalid then resumeMs = card.resumeMs
            m.top.playRequested = { item: card.item, resumeMs: resumeMs }
        end if
        return true
    else if key = "options"
        removeFocused()
        return true
    end if
    ' BACK and everything else bubble to the app.
    return false
end function
