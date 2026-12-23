' LiveScreen glue. Rules live in source/analog (pure, host-tested); this file only maps SceneGraph events to them
' and draws the result. Not exercised on a device.

sub init()
    m.tokens = AnaloUi_tokens()
    m.timing = AnaloLive_timing()
    m.player = m.top.findNode("player")
    m.menu = m.top.findNode("menu")
    m.dialog = m.top.findNode("exitDialog")
    m.ui = invalid
    m.tunedChannelId = invalid
    m.urlReqId = 0
    m.settledFor = invalid
    m.entrySignature = ""
    m.overlayTimer = m.top.findNode("overlayTimer")
    m.typingTimer = m.top.findNode("typingTimer")
    m.settleTimer = m.top.findNode("settleTimer")
    m.overlayTimer.duration = m.timing.overlaySeconds
    m.settleTimer.duration = m.timing.settleSeconds
    m.overlayTimer.observeField("fire", "onOverlayTimer")
    m.typingTimer.observeField("fire", "onTypingTimer")
    m.settleTimer.observeField("fire", "onSettleTimer")
    m.player.observeField("playerState", "onPlayerState")
    m.player.observeField("errorKind", "onPlayerError")
    m.menu.observeField("activated", "onMenuActivated")
    m.dialog.observeField("choice", "onDialogChoice")
    layout()
    render()
end sub

sub layout()
    t = m.tokens
    c = t.colors
    s = t.safe
    scrim = m.top.findNode("infoScrim")
    scrim.translation = [0, t.screen.height - 380]
    scrim.width = t.screen.width
    scrim.height = 380
    scrim.color = "0x0B111BD9"
    m.top.findNode("infoNumber").color = c.textPrimary
    m.top.findNode("infoName").color = c.textPrimary
    m.top.findNode("infoCategory").color = c.textSecondary
    m.top.findNode("infoHint").color = c.textSecondary
    m.top.findNode("infoNumber").translation = [s.x, t.screen.height - s.y - 220]
    m.top.findNode("infoLogo").translation = [s.x + 200, t.screen.height - s.y - 230]
    m.top.findNode("infoLogo").width = 120
    m.top.findNode("infoLogo").height = 90
    m.top.findNode("infoName").translation = [s.x + 200, t.screen.height - s.y - 190]
    m.top.findNode("infoCategory").translation = [s.x + 200, t.screen.height - s.y - 110]
    hint = m.top.findNode("infoHint")
    hint.width = 700
    hint.translation = [s.x + s.width - 700, t.screen.height - s.y - 60]

    panel = m.top.findNode("categoryPanel")
    panel.width = 700
    panel.height = 170
    panel.color = "0x0E1117BD"
    m.top.findNode("categoryBanner").translation = [(t.screen.width - 700) / 2, s.y]
    name = m.top.findNode("categoryName")
    name.width = 700
    name.translation = [0, 12]
    name.color = c.textPrimary
    cpos = m.top.findNode("categoryPosition")
    cpos.width = 700
    cpos.translation = [0, 110]
    cpos.color = c.textSecondary

    bg = m.top.findNode("numberBackground")
    bg.width = 760
    bg.height = 300
    bg.color = "0x0E1117D1"
    m.top.findNode("numberPanel").translation = [s.x + s.width - 760, s.y]
    digits = m.top.findNode("numberDigits")
    digits.width = 720
    digits.translation = [0, 12]
    status = m.top.findNode("numberStatus")
    status.width = 720
    status.translation = [0, 116]
    dialHint = m.top.findNode("numberDialHint")
    dialHint.width = 720
    dialHint.translation = [0, 176]
    dialHint.color = c.textSecondary

    eb = m.top.findNode("errorBackground")
    eb.width = 1200
    eb.height = 220
    eb.color = "0x0E1117DB"
    m.top.findNode("errorPanel").translation = [(t.screen.width - 1200) / 2, (t.screen.height - 220) / 2]
    et = m.top.findNode("errorText")
    et.width = 1120
    et.translation = [40, 40]
    et.color = c.textPrimary

    emptyBox = m.top.findNode("emptyState")
    emptyBox.translation = [s.x, 380]
    for each id in ["emptyTitle", "emptyHint"]
        node = m.top.findNode(id)
        node.width = s.width
    end for
    m.top.findNode("emptyTitle").color = c.textPrimary
    m.top.findNode("emptyHint").translation = [0, 100]
    m.top.findNode("emptyHint").color = c.textSecondary
end sub

' ---- inputs --------------------------------------------------------------------------------------------------------

sub onCatalog()
    cats = m.top.categories
    if cats = invalid then cats = []
    analog = AnaloAnalog_initial(cats, m.top.wraparound)
    sel = m.top.initialSelection
    if sel <> invalid and sel.categoryId <> invalid
        analog = AnaloAnalog_restored(analog, sel.categoryId, sel.channelId, sel.lastByCategory)
    end if
    if m.ui <> invalid
        ' Catalog refresh: keep what the viewer is watching when it is still authorized.
        analog = AnaloAnalog_restored(analog, m.ui.analog.categoryId, m.ui.analog.channelId, m.ui.analog.lastByCategory)
    end if
    m.ui = AnaloLive_new(analog)
    m.tunedChannelId = invalid
    render()
    if m.top.active then tune()
end sub

sub onActive()
    if m.top.active
        m.top.setFocus(true)
        if m.ui <> invalid and m.tunedChannelId = invalid then tune()
    else
        m.settleTimer.control = "stop"
        m.player.command = "stop"
        m.tunedChannelId = invalid
    end if
end sub

' ---- state and side effects ----------------------------------------------------------------------------------------

sub applyUi(nextUi as object)
    prev = m.ui
    m.ui = nextUi
    if prev <> invalid
        if prev.menuOpen <> nextUi.menuOpen then syncMenu()
        if prev.exitDialogOpen <> nextUi.exitDialogOpen then syncDialog()
        if nextUi.analog.channelId <> prev.analog.channelId
            m.settleTimer.control = "stop"
            m.settleTimer.control = "start"
        end if
        if nextUi.infoVisible and (nextUi.infoRevision <> prev.infoRevision or not prev.infoVisible)
            m.overlayTimer.control = "stop"
            m.overlayTimer.control = "start"
        end if
    end if
    syncEntryTimer()
    render()
    if nextUi.exitRequested and (prev = invalid or not prev.exitRequested) then m.top.exitRequested = true
end sub

sub syncMenu()
    if m.ui.menuOpen
        m.menu.showSettings = m.top.isAdministrator
        m.menu.profileName = m.top.profileName
        m.menu.favoriteState = favoriteState()
        m.menu.visible = true
        m.menu.open = false
        m.menu.open = true
    else
        m.menu.visible = false
        m.top.setFocus(true)
    end if
end sub

sub syncDialog()
    if m.ui.exitDialogOpen
        m.dialog.visible = true
        m.dialog.open = false
        m.dialog.open = true
    else
        m.dialog.visible = false
        m.top.setFocus(true)
    end if
end sub

function favoriteState() as string
    ports = m.top.ports
    channel = AnaloAnalog_currentChannel(m.ui.analog)
    if channel = invalid then return "none"
    if ports <> invalid and ports.isFavorite <> invalid and ports.toggleFavorite <> invalid then
        if ports.isFavorite(m.top.profileId, channel.id) then return "remove"
        return "add"
    end if
    ' Field protocol (S10): the host owns the list and answers through `favorites`.
    if m.top.favorites <> invalid then
        for each id in m.top.favorites
            if id = channel.id then return "remove"
        end for
        return "add"
    end if
    return "none"
end function

' Typing commits after a pause (1.5 s); a miss clears itself (1.6 s); the dial has no timeout.
sub syncEntryTimer()
    e = m.ui.numberEntry
    signature = ""
    if e <> invalid then signature = e.digits + "|" + e.dialing.toStr() + "|" + e.notFound.toStr()
    if signature = m.entrySignature then return
    m.entrySignature = signature
    m.typingTimer.control = "stop"
    if e = invalid or e.dialing then return
    m.typingTimer.duration = m.timing.typingSeconds
    if e.notFound then m.typingTimer.duration = m.timing.notFoundSeconds
    m.typingTimer.control = "start"
end sub

sub onOverlayTimer()
    if m.ui = invalid then return
    applyUi(AnaloLive_hideInfo(m.ui, m.ui.infoRevision))
end sub

sub onTypingTimer()
    if m.ui = invalid or m.ui.numberEntry = invalid then return
    applyUi(AnaloLive_commitNumber(m.ui))
end sub

' Coalesces rapid channel changes: only the latest candidate is tuned, and one player session at a time.
sub onSettleTimer()
    tune()
end sub

sub tune()
    if m.ui = invalid or not m.top.active then return
    channel = AnaloAnalog_currentChannel(m.ui.analog)
    if channel = invalid then return
    if channel.id = m.tunedChannelId and m.ui.playback <> "error" then return
    ports = m.top.ports
    if ports = invalid or ports.streamUrl = invalid
        ' Field protocol (S10): ask the host (it re-checks authorization and resolves the URL), then play on urlResult.
        m.urlReqId = m.urlReqId + 1
        m.tunedChannelId = channel.id
        m.top.urlRequest = { reqId: m.urlReqId, channelId: channel.id }
        setPlayback("loading")
        return
    end if
    ' Authorization is checked again right before playback (AGENTS.md).
    if ports.canPlay <> invalid
        if not ports.canPlay(m.top.profileId, channel.id) then
            setPlayback("error")
            return
        end if
    end if
    url = ports.streamUrl(channel.id)
    if url = invalid or url = ""
        setPlayback("error")
        return
    end if
    m.tunedChannelId = channel.id
    m.player.ports = ports
    m.player.content = { profileId: m.top.profileId, id: channel.id, url: url, title: channel.name, isLive: true }
    setPlayback("loading")
end sub

' Host answer to urlRequest. A stale answer (older request or another channel) is dropped.
sub onUrlResult()
    r = m.top.urlResult
    if r = invalid or m.ui = invalid then return
    if r.reqId <> m.urlReqId then return
    channel = AnaloAnalog_currentChannel(m.ui.analog)
    if channel = invalid or channel.id <> r.channelId then return
    if r.url = invalid or r.url = "" then
        setPlayback("error")
        return
    end if
    m.player.content = { profileId: m.top.profileId, id: channel.id, url: r.url, title: channel.name, isLive: true }
    setPlayback("loading")
end sub

sub onFavoritesSet()
    if m.ui = invalid then return
    m.menu.favoriteState = favoriteState()
end sub

sub setPlayback(state as string)
    if m.ui = invalid or m.ui.playback = state then return
    applyUi(AnaloLive_with(m.ui, { playback: state }))
end sub

sub onPlayerState()
    state = m.player.playerState
    if m.ui = invalid then return
    if state = "playing"
        setPlayback("playing")
        channel = AnaloAnalog_currentChannel(m.ui.analog)
        ' Only a channel that actually started playing is remembered (never a failed or transient candidate).
        if channel <> invalid and channel.id = m.tunedChannelId and m.settledFor <> channel.id
            m.settledFor = channel.id
            a = m.ui.analog
            m.top.settled = { categoryId: a.categoryId, channelId: a.channelId, lastByCategory: a.lastByCategory }
        end if
    else if state = "buffering" or state = "loading"
        if m.ui.playback <> "error" then setPlayback("loading")
    end if
end sub

sub onPlayerError()
    if m.player.errorKind <> "None" and m.player.errorKind <> "" then setPlayback("error")
end sub

' ---- quick menu and dialog -----------------------------------------------------------------------------------------

sub onMenuActivated()
    id = m.menu.activated.id
    if id = "live"
        applyUi(AnaloLive_closeMenu(m.ui))
    else if id = "dial"
        applyUi(AnaloLive_openDialFromMenu(m.ui))
    else if id = "favorite"
        channel = AnaloAnalog_currentChannel(m.ui.analog)
        ports = m.top.ports
        if channel <> invalid and ports <> invalid and ports.toggleFavorite <> invalid
            ports.toggleFavorite(m.top.profileId, channel.id)
            m.menu.favoriteState = favoriteState()
            m.menu.open = false
            m.menu.open = true
        else if channel <> invalid
            m.top.favoriteToggleRequested = { channelId: channel.id }
            m.menu.open = false
            m.menu.open = true
        end if
    else
        m.top.menuAction = { id: id }
    end if
end sub

sub onDialogChoice()
    if m.dialog.choice = "confirm" then applyUi(AnaloLive_confirmExit(m.ui)) else applyUi(AnaloLive_cancelExit(m.ui))
end sub

' ---- keys ----------------------------------------------------------------------------------------------------------

function onKeyEvent(key as string, press as boolean) as boolean
    if m.ui = invalid then return false
    if not press
        ' Releases of keys this screen owns are consumed so they do not bubble.
        return key = "back" or key = "options" or key = "up" or key = "down" or key = "left" or key = "right" or key = "OK"
    end if
    return handleKey(key)
end function

function handleKey(key as string) as boolean
    if m.ui = invalid then return false
    r = AnaloLive_onKey(m.ui, key)
    if r.handled then applyUi(r.ui)
    return r.handled
end function

' ---- drawing -------------------------------------------------------------------------------------------------------

sub render()
    if m.ui = invalid
        showEmpty()
        return
    end if
    channel = AnaloAnalog_currentChannel(m.ui.analog)
    hasPlayer = channel <> invalid
    m.top.findNode("emptyState").visible = not hasPlayer
    if not hasPlayer
        showEmpty()
        m.top.findNode("info").visible = false
        m.top.findNode("infoScrim").visible = false
        m.top.findNode("categoryBanner").visible = false
        m.top.findNode("numberPanel").visible = false
        m.top.findNode("errorPanel").visible = false
        return
    end if
    err = m.ui.playback = "error"
    showInfo = (m.ui.infoVisible or err) and m.ui.numberEntry = invalid
    m.top.findNode("info").visible = showInfo
    m.top.findNode("infoScrim").visible = showInfo
    if showInfo then drawInfo(channel)
    banner = m.ui.categoryBannerVisible and m.ui.infoVisible and m.ui.numberEntry = invalid
    m.top.findNode("categoryBanner").visible = banner
    if banner then drawCategoryBanner()
    m.top.findNode("numberPanel").visible = m.ui.numberEntry <> invalid
    if m.ui.numberEntry <> invalid then drawNumberPanel()
    m.top.findNode("errorPanel").visible = err
    if err then m.top.findNode("errorText").text = AnaloUi_tr("playback_error")
end sub

function categoryLabel() as string
    category = AnaloAnalog_currentCategory(m.ui.analog)
    if category = invalid then return ""
    if category.id = AnaloAnalog_favoritesId() then return AnaloUi_tr("favorites_title")
    return category.name
end function

sub drawInfo(channel as object)
    m.top.findNode("infoNumber").text = AnaloLive_formatNumber(channel.number)
    m.top.findNode("infoName").text = channel.name
    m.top.findNode("infoCategory").text = categoryLabel()
    m.top.findNode("infoHint").text = AnaloUi_tr("live_menu_hint")
    logo = m.top.findNode("infoLogo")
    hasLogo = channel.logo <> invalid and Left(LCase(channel.logo), 4) = "http"
    logo.visible = hasLogo
    if hasLogo then logo.uri = channel.logo
end sub

sub drawCategoryBanner()
    m.top.findNode("categoryName").text = categoryLabel()
    cpos = AnaloAnalog_categoryPosition(m.ui.analog)
    text = ""
    if cpos <> invalid then text = AnaloLive_format(AnaloUi_tr("category_banner_position"), [cpos.index, cpos.count])
    m.top.findNode("categoryPosition").text = text
end sub

sub drawNumberPanel()
    e = m.ui.numberEntry
    value = AnaloAnalog_entryValue(e)
    match = invalid
    if value <> invalid then match = AnaloAnalog_channelByNumber(m.ui.analog, value)
    p = AnaloLive_numberPanel(e, match)
    c = m.tokens.colors
    digits = m.top.findNode("numberDigits")
    digits.text = p.shown
    digits.color = c.textPrimary
    if e.notFound then digits.color = c.error
    status = m.top.findNode("numberStatus")
    if p.missNumber <> invalid
        status.text = AnaloLive_format(AnaloUi_tr("number_no_channel"), [p.missNumber])
        status.color = c.error
    else
        status.text = p.matchName
        status.color = c.textPrimary
    end if
    hint = m.top.findNode("numberDialHint")
    hint.visible = e.dialing
    if e.dialing then hint.text = AnaloUi_tr("live_dial_hint")
end sub

sub showEmpty()
    title = AnaloUi_tr("empty_title")
    hint = AnaloUi_tr("live_empty_hint")
    if m.top.loading
        title = AnaloUi_tr("state_loading")
        hint = ""
    else if not m.top.isAdministrator
        title = AnaloUi_tr("state_restricted_empty")
        hint = AnaloUi_tr("live_empty_hint")
    end if
    m.top.findNode("emptyTitle").text = title
    m.top.findNode("emptyHint").text = hint
    m.top.findNode("emptyState").visible = true
end sub
