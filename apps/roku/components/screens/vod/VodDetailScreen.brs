sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    m.title = m.top.findNode("title")
    m.meta = m.top.findNode("meta")
    m.barTrack = m.top.findNode("barTrack")
    m.barFill = m.top.findNode("barFill")
    m.progressText = m.top.findNode("progressText")
    m.actions = m.top.findNode("actions")
    m.message = m.top.findNode("message")
    m.plot = m.top.findNode("plot")
    m.credits = m.top.findNode("credits")
    m.seasonClip = m.top.findNode("seasonClip")
    m.seasonGroup = m.top.findNode("seasons")
    m.heading = m.top.findNode("episodesHeading")
    m.list = m.top.findNode("episodes")
    m.backdrop = m.top.findNode("backdrop")
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    bg.color = t.colors.background
    m.backdrop.width = t.screen.width
    m.backdrop.height = t.screen.height
    scrim = m.top.findNode("scrim")
    scrim.width = t.screen.width
    scrim.height = t.screen.height
    scrim.color = "0x0B111BCC"
    x = t.safe.x
    m.title.translation = [x, t.safe.y]
    m.title.width = 1500
    m.title.color = t.colors.textPrimary
    m.meta.translation = [x, 126]
    m.meta.width = 1200
    m.meta.color = t.colors.textSecondary
    m.barTrack.translation = [x, 176]
    m.barTrack.width = 480
    m.barTrack.height = 8
    m.barTrack.color = t.colors.surfaceElevated
    m.barFill.translation = [x, 176]
    m.barFill.height = 8
    m.barFill.color = t.colors.accent
    m.progressText.translation = [x + 504, 160]
    m.progressText.width = 600
    m.progressText.color = t.colors.textSecondary
    m.actions.translation = [x, 200]
    m.message.translation = [x, 320]
    m.message.width = 1200
    m.message.color = t.colors.textSecondary
    m.plot.translation = [x, 304]
    m.plot.width = 1100
    m.plot.height = 168
    m.plot.color = t.colors.textPrimary
    m.credits.translation = [1300, 304]
    m.credits.width = 524
    m.credits.height = 300
    m.credits.color = t.colors.textSecondary
    m.seasonClip.translation = [x, 480]
    margin = t.focus.ringWidth + t.focus.ringGap
    m.seasonClip.clippingRect = [-margin, -margin, t.safe.width + 2 * margin, 88 + 2 * margin]
    m.heading.translation = [x, 580]
    m.heading.color = t.colors.textPrimary
    m.list.translation = [x, 630]
    m.item = invalid
    m.info = {}
    m.progress = {}
    m.episodeList = []
    m.seasonList = []
    m.season = invalid
    m.favorite = false
    m.zone = "actions"
    m.actionNodes = []
    m.seasonNodes = []
    m.card = invalid
    m.primary = invalid
    m.actionIndex = 0
    m.seasonIndex = 0
    m.offset = 0
    m.list.observeField("itemSelected", "onEpisodeSelected")
    m.top.observeField("focusedChild", "onFocusIn")
end sub

' --------------------------------------------------------------- data in

sub onItemSet()
    m.item = m.top.item
    m.info = {}
    m.progress = {}
    m.episodeList = []
    m.seasonList = []
    m.season = invalid
    m.zone = "actions"
    p = m.top.ports
    pid = profileId()
    m.favorite = m.top.isFavorite
    if p <> invalid
        if p.isFavorite <> invalid then m.favorite = (p.isFavorite(pid, m.item.id) = true)
    end if
    art = m.item.artwork
    if art <> invalid and art <> "" then m.backdrop.uri = art else m.backdrop.uri = ""
    if m.top.kind = "movies" then loadProgress([m.item.id])
    m.top.loadState = "loading"
    hasLoader = false
    if p <> invalid
        if p.loadDetail <> invalid then hasLoader = true
    end if
    if hasLoader
        result = p.loadDetail(m.item, m.top.kind)
        if result = invalid
            m.top.loadState = "error"
        else
            m.top.detail = result
        end if
    else
        m.top.detailRequested = { item: m.item, kind: m.top.kind }
    end if
    render()
end sub

sub onProgressSet()
    r = m.top.progressMap
    if r = invalid then return
    m.progress = r
    render()
end sub

sub onFavoriteSet()
    m.favorite = m.top.isFavorite
    render()
end sub

sub onDetailSet()
    d = m.top.detail
    if d = invalid then return
    m.info = {}
    if d.info <> invalid then m.info = d.info
    if m.top.kind = "series"
        ' Never trust source order: group and sort.
        m.episodeList = AnaloVod_episodes(d)
        m.seasonList = AnaloVod_groupSeasons(m.episodeList)
        flat = []
        for each s in m.seasonList
            for each e in s.episodes
                flat.Push(e)
            end for
        end for
        m.episodeList = flat
        ids = []
        for each e in flat
            ids.Push(e.id)
        end for
        loadProgress(ids)
    end if
    m.top.loadState = "loaded"
    render()
end sub

sub loadProgress(ids as Object)
    p = m.top.ports
    hasPort = false
    if p <> invalid
        if p.loadProgress <> invalid then hasPort = true
    end if
    if hasPort
        m.progress = {}
        r = p.loadProgress(profileId(), ids)
        if r <> invalid then m.progress = r
    else
        m.top.progressRequested = { profileId: profileId(), ids: ids }
    end if
end sub

function profileId() as String
    pr = m.top.profile
    if pr <> invalid and pr.id <> invalid then return pr.id
    return ""
end function

' --------------------------------------------------------------- rendering

sub render()
    if m.item = invalid or m.title = invalid then return
    isSeries = (m.top.kind = "series")
    state = m.top.loadState
    m.title.text = m.item.title
    metaText = AnaloVod_detailMeta(AnaloVod_detailYear(m.item, m.info), movieDuration(), m.info.rating)
    if metaText <> invalid then m.meta.text = metaText else m.meta.text = ""
    m.plot.text = ""
    if m.info.plot <> invalid then m.plot.text = m.info.plot
    renderCredits()
    if m.info.backdrops <> invalid and m.info.backdrops.Count() > 0 then m.backdrop.uri = m.info.backdrops[0]
    m.message.visible = false
    m.heading.visible = false
    m.list.visible = false
    m.seasonClip.visible = false
    m.barTrack.visible = false
    m.barFill.visible = false
    m.progressText.visible = false

    specs = []
    if not isSeries
        act = AnaloVod_movieAction(m.item, m.info, m.progress[m.item.id])
        if act.resume
            specs.Push({ id: "primary", text: AnaloVod_fmt(AnaloUi_tr("detail_resume"), [AnaloVod_formatClock(act.positionMs)]), variant: "primary" })
        else
            specs.Push({ id: "primary", text: AnaloUi_tr("detail_play"), variant: "primary" })
        end if
        specs.Push({ id: "favorite", text: favoriteText(), variant: "secondary" })
        if act.resume then specs.Push({ id: "startover", text: AnaloUi_tr("detail_start_over"), variant: "secondary" })
        showProgress(act.fraction, act.progressKey, act.progressArgs)
    else if state = "loaded" and m.episodeList.Count() > 0
        card = AnaloVod_continueCard(m.episodeList, m.progress)
        m.card = card
        prim = AnaloVod_seriesPrimary(m.episodeList, card, AnaloUi_tr("series_episode_code"))
        m.primary = prim
        specs.Push({ id: "primary", text: AnaloVod_fmt(AnaloUi_tr(prim.labelKey), prim.args), variant: "primary" })
        specs.Push({ id: "favorite", text: favoriteText(), variant: "secondary" })
        if prim.resume then specs.Push({ id: "startover", text: AnaloVod_fmt(AnaloUi_tr(prim.startOverKey), prim.startOverArgs), variant: "secondary" })
        showProgress(prim.fraction, prim.labelKey, prim.args)
        if m.season = invalid then m.season = AnaloVod_defaultSeason(m.seasonList, card)
        renderSeasons()
        renderEpisodes()
    else if state = "loaded"
        m.message.text = AnaloUi_tr("series_no_episodes")
        m.message.visible = true
        specs.Push({ id: "back", text: AnaloUi_tr("series_back"), variant: "secondary" })
    else if state = "error"
        m.message.text = AnaloUi_tr("series_load_error")
        m.message.visible = true
        specs.Push({ id: "retry", text: AnaloUi_tr("series_retry"), variant: "primary" })
        specs.Push({ id: "back", text: AnaloUi_tr("series_back"), variant: "secondary" })
    else
        m.message.text = AnaloUi_tr("series_loading")
        m.message.visible = true
        specs.Push({ id: "back", text: AnaloUi_tr("series_back"), variant: "secondary" })
    end if
    if m.message.visible then m.plot.text = ""
    buildActions(specs)
end sub

function movieDuration() as Dynamic
    if m.top.kind <> "movies" then return invalid
    if m.item.durationMs <> invalid then return m.item.durationMs
    return m.info.durationMs
end function

function favoriteText() as String
    if m.favorite then return AnaloUi_tr("favorite_remove")
    return AnaloUi_tr("favorite_add")
end function

sub showProgress(fraction as Dynamic, key as Dynamic, args as Object)
    if key = invalid then return
    if fraction <> invalid
        m.barTrack.visible = true
        m.barFill.visible = true
        m.barFill.width = 480 * fraction
    end if
    m.progressText.text = AnaloVod_fmt(AnaloUi_tr(key), args)
    m.progressText.visible = true
end sub

sub renderCredits()
    lines = []
    if m.info.cast <> invalid then lines.Push(AnaloUi_tr("detail_cast") + ": " + m.info.cast)
    if m.info.genre <> invalid then lines.Push(AnaloUi_tr("detail_genre") + ": " + m.info.genre)
    if m.info.director <> invalid then lines.Push(AnaloUi_tr("detail_director") + ": " + m.info.director)
    m.credits.text = AnaloVod_join(lines, Chr(10))
end sub

sub buildActions(specs as Object)
    m.actions.removeChildrenIndex(m.actions.getChildCount(), 0)
    m.actionNodes = []
    x = 0
    for each s in specs
        b = m.actions.createChild("AnaloButton")
        b.variant = s.variant
        b.text = s.text
        b.id = s.id
        b.observeField("activated", "onAction")
        sz = b.measuredSize
        b.translation = [x, 0]
        x = x + sz[0] + m.tokens.spacing.s
        m.actionNodes.Push(b)
    end for
end sub

sub renderSeasons()
    m.seasonGroup.removeChildrenIndex(m.seasonGroup.getChildCount(), 0)
    m.seasonNodes = []
    m.seasonClip.visible = true
    x = 0
    for each s in m.seasonList
        b = m.seasonGroup.createChild("AnaloButton")
        b.variant = "tab"
        b.text = AnaloVod_fmt(AnaloUi_tr("series_season_label"), [s.number])
        b.active = (s.number = m.season)
        b.id = "season" + Str(s.number).Trim()
        b.observeField("activated", "onSeason")
        sz = b.measuredSize
        b.translation = [x, 0]
        m.seasonNodes.Push({ node: b, x: x, width: sz[0], number: s.number })
        x = x + sz[0] + m.tokens.spacing.s
    end for
    m.offset = 0
    m.seasonGroup.translation = [0, 0]
end sub

sub renderEpisodes()
    s = AnaloVod_findSeason({ seasons: m.seasonList }, m.season)
    if s = invalid then return
    m.heading.text = AnaloVod_fmt(AnaloUi_tr("series_episodes_heading"), [s.number])
    m.heading.visible = true
    root = CreateObject("roSGNode", "ContentNode")
    shortFmt = AnaloUi_tr("series_episode_short")
    watched = AnaloUi_tr("series_episode_watched")
    progFmt = AnaloUi_tr("series_episode_progress")
    for each e in s.episodes
        n = root.createChild("ContentNode")
        n.id = e.id
        pr = m.progress[e.id]
        n.title = AnaloVod_episodeLine(e, pr, shortFmt, watched, progFmt)
        if AnaloVod_isCompleted(pr) then
            if e.durationMs <> invalid then n.playStart = Int(e.durationMs / 1000)
        else if pr <> invalid and pr.positionMs <> invalid
            n.playStart = Int(pr.positionMs / 1000)
        end if
        if e.durationMs <> invalid then n.length = Int(e.durationMs / 1000)
    end for
    m.list.content = root
    m.list.visible = true
end sub

' --------------------------------------------------------------- actions

sub onAction(event as Object)
    id = event.getRoSGNode().id
    if id = "primary"
        if m.top.kind = "movies"
            act = AnaloVod_movieAction(m.item, m.info, m.progress[m.item.id])
            requestPlay(m.item, act.positionMs, false)
        else
            requestPlay(m.primary.episode, m.primary.resumeMs, false)
        end if
    else if id = "startover"
        target = m.item
        if m.top.kind = "series" then target = m.primary.episode
        requestPlay(target, 0, true)
    else if id = "favorite"
        toggleFavorite()
    else if id = "retry"
        onItemSet()
    else if id = "back"
        m.top.backRequested = true
    end if
end sub

sub requestPlay(item as Object, resumeMs as Integer, startOver as Boolean)
    seriesId = ""
    if item.seriesId <> invalid then seriesId = item.seriesId
    m.top.playRequested = { item: item, resumeMs: resumeMs, startOver: startOver, seriesId: seriesId }
end sub

sub toggleFavorite()
    p = m.top.ports
    hasPort = false
    if p <> invalid
        if p.toggleFavorite <> invalid then hasPort = true
    end if
    if hasPort
        r = p.toggleFavorite(profileId(), m.item.id)
        if r = invalid then return
        m.favorite = (r = true)
    else
        ' Optimistic: the host persists and may correct it by setting isFavorite.
        m.favorite = not m.favorite
        m.top.favoriteToggleRequested = { profileId: profileId(), id: m.item.id, favorite: m.favorite }
    end if
    for each b in m.actionNodes
        if b.id = "favorite" then b.text = favoriteText()
    end for
end sub

sub onSeason(event as Object)
    id = event.getRoSGNode().id
    for each s in m.seasonNodes
        if s.node.id = id then m.season = s.number
    end for
    for each s in m.seasonNodes
        s.node.active = (s.number = m.season)
    end for
    renderEpisodes()
end sub

sub onEpisodeSelected()
    idx = m.list.itemSelected
    s = AnaloVod_findSeason({ seasons: m.seasonList }, m.season)
    if s = invalid then return
    if idx < 0 or idx >= s.episodes.Count() then return
    e = s.episodes[idx]
    dec = Analo_Progress_resumeDecision(m.progress[e.id], e.durationMs)
    resumeMs = 0
    if dec.type = "Resume" then resumeMs = dec.positionMs
    requestPlay(e, resumeMs, false)
end sub

' --------------------------------------------------------------- focus and keys

sub onFocusIn()
    if not m.top.hasFocus() then return
    m.zone = "actions"
    focusAction(0)
end sub

sub focusAction(i as Integer)
    if m.actionNodes.Count() = 0 then return
    if i < 0 then i = 0
    if i >= m.actionNodes.Count() then i = m.actionNodes.Count() - 1
    m.actionIndex = i
    m.actionNodes[i].setFocus(true)
end sub

sub focusSeason(i as Integer)
    if i < 0 or i >= m.seasonNodes.Count() then return
    m.seasonIndex = i
    b = m.seasonNodes[i]
    margin = m.tokens.focus.ringWidth + m.tokens.focus.ringGap
    m.offset = AnaloUi_scrollOffset(b.x, b.width, m.tokens.safe.width, m.offset, margin)
    m.seasonGroup.translation = [m.offset, 0]
    b.node.setFocus(true)
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "back"
        m.top.backRequested = true
        return true
    end if
    if m.zone = "actions"
        i = m.actionIndex
        if i = invalid then i = 0
        if key = "right"
            focusAction(i + 1)
            return true
        else if key = "left"
            focusAction(i - 1)
            return true
        else if key = "down" and m.seasonNodes.Count() > 0
            m.zone = "seasons"
            n = 0
            for k = 0 to m.seasonNodes.Count() - 1
                if m.seasonNodes[k].number = m.season then n = k
            end for
            focusSeason(n)
            return true
        end if
    else if m.zone = "seasons"
        i = m.seasonIndex
        if key = "right"
            focusSeason(i + 1)
            return true
        else if key = "left"
            focusSeason(i - 1)
            return true
        else if key = "up"
            m.zone = "actions"
            focusAction(0)
            return true
        else if key = "down" and m.list.visible
            m.zone = "episodes"
            m.list.setFocus(true)
            return true
        end if
    else if m.zone = "episodes"
        ' The list consumes UP/DOWN inside itself; UP reaches us only at the first row.
        if key = "up"
            m.zone = "seasons"
            n = 0
            for k = 0 to m.seasonNodes.Count() - 1
                if m.seasonNodes[k].number = m.season then n = k
            end for
            focusSeason(n)
            return true
        else if key = "down"
            return true
        end if
    end if
    return false
end function
