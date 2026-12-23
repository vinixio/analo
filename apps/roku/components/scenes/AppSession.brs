' AppScene part: startup flow, administrator gate, profile session, settings and source handlers, data for screens,
' favorites, progress and playback. Credentials and stream URLs are never logged or printed here.

' ---- startup ---------------------------------------------------------------------------------------------------------

sub startFlow()
    svc = Analo_Profiles_services(m.global)
    AnaloApp_ensureProfiles(svc.store)
#if DEMO_MODE
    if m.top.seedDemoSource and svc.store.source.get() = invalid then
        seed = Demo_seedSource()
        if seed <> invalid then svc.store.source.set(seed)
    end if
#end if
    hasSource = svc.store.source.get() <> invalid
    if AppFlow_entry(hasSource) = "picker" then
        startCatalog()
        AppNav_reset(m.nav, "picker", { startup: true })
    else
        AppNav_reset(m.nav, "noSource")
    end if
    showTop()
end sub

' ---- administrator gate (PIN when one is set, per Android) ------------------------------------------------------------

sub requestGate(action as string, context as dynamic)
    m.gateSeq = m.gateSeq + 1
    m.gatePending = { action: action, context: context, seq: m.gateSeq }
    m.gate.visible = true
    m.gate.request = action
end sub

sub onGateUnlocked()
    p = m.gatePending
    if p = invalid then return
    m.gatePending = invalid
    m.gate.visible = false
    if p.action = "openSettings" then
        pushScreen("settings")
    else if p.action = "profile" then
        profile = findProfile(p.context.profileId)
        if profile <> invalid then activateProfile(profile)
    else if p.action = "settingsAction" then
        node = m.screens["settings"]
        if node <> invalid then node.gateResult = { id: p.context.id, granted: true }
        activateCurrent()
    end if
end sub

sub onGateCancelled()
    p = m.gatePending
    if p = invalid then return
    m.gatePending = invalid
    m.gate.visible = false
    if p.action = "settingsAction" then
        node = m.screens["settings"]
        if node <> invalid then node.gateResult = { id: p.context.id, granted: false }
    end if
    activateCurrent()
end sub

' ---- profiles ----------------------------------------------------------------------------------------------------------

function findProfile(id as string) as dynamic
    svc = Analo_Profiles_services(m.global)
    return svc.store.profiles.get(id)
end function

sub reloadPicker(node as object)
    svc = Analo_Profiles_services(m.global)
    startup = true
    params = AppNav_top(m.nav).params
    if params <> invalid then startup = params.startup = true
    node.profiles = AnaloApp_ensureProfiles(svc.store)
    node.activeId = ""
    if m.profile <> invalid then node.activeId = m.profile.id
    node.pinSet = svc.security.isPinSet()
    node.blockBack = false
    ' Managing is offered at the startup gate and to administrators; the manager itself asks for the PIN when one is set.
    node.canManage = startup or isAdministrator()
end sub

' Starts a session for a profile: previous playback, focus and screens are dropped (INTERACTION: profile switch).
sub activateProfile(profile as object)
    svc = Analo_Profiles_services(m.global)
    destroyAllScreens()
    m.profile = profile
    m.policy = svc.store.policy.get(profile.id)
    m.favorites = svc.store.favorites.get(profile.id)
    m.liveSelection = invalid
    m.lastLiveSignature = ""
    m.lastVodSignature = {}
    startCatalog()
    ids = AppFlow_startStack(profile)
    if ids[ids.Count() - 1] = "movies" or ids[ids.Count() - 1] = "series" then catWant(ids[ids.Count() - 1])
    resetStack(ids)
end sub

' ---- settings ------------------------------------------------------------------------------------------------------------

sub onSettingsGateRequest()
    node = m.screens["settings"]
    if node = invalid then return
    req = node.gateRequest
    requestGate("settingsAction", { id: req.id, action: req.action })
end sub

sub onEditSource()
    pushScreen("sourceForm")
end sub

sub onRemoveSource()
    svc = Analo_Profiles_services(m.global)
    svc.store.source.clear()
    resetCatalogCache()
    node = m.screens["settings"]
    if node <> invalid then node.current = invalid
    ' Back to the no-source state; the profile session ends with it (nothing is shown without a source).
    m.profile = invalid
    destroyAllScreens()
    resetStack(["noSource"])
end sub

sub onLanguageRequested()
    node = m.screens["settings"]
    if node = invalid then return
    code = node.languageRequested.language
    if AnaloApp_languageSet(code) then
        applyLanguage(code)
        ' Every screen is rebuilt so all texts follow the new language; the stack stays as it is.
        destroyAllScreens()
        showTop()
    end if
end sub

' ---- source form ------------------------------------------------------------------------------------------------------

sub onSourceTest()
    node = m.screens["sourceForm"]
    if node = invalid then return
    config = node.testRequest.config
    request = AppSource_probeRequest(config)
    if request = invalid then
        node.testResult = { ok: false, error: "invalid" }
        return
    end if
    httpSend(request, { kind: "probe", config: config })
end sub

sub onProbeResult(ctx as object, result as object)
    node = m.screens["sourceForm"]
    if node = invalid then return
    node.testResult = AppSource_interpretProbe(ctx.config, result)
end sub

sub onSourceSave()
    node = m.screens["sourceForm"]
    if node = invalid then return
    config = node.saveRequest.config
    svc = Analo_Profiles_services(m.global)
    r = svc.store.source.set(config)
    if not r.ok then
        node.saveResult = { ok: false, error: "invalid" }
        return
    end if
    resetCatalogCache()
    m.pendingSave = true
    startCatalog()
    finishPendingSave()
end sub

' Called when the repository state changes while a save waits for the first load.
sub finishPendingSave()
    if m.pendingSave <> true then return
    node = m.screens["sourceForm"]
    if node = invalid then
        m.pendingSave = false
        return
    end if
    if m.repoState = "ready" then
        m.pendingSave = false
        node.saveResult = { ok: true, channelCount: 0 }
    else if m.repoState = "error" then
        m.pendingSave = false
        code = "network"
        if m.repoError <> invalid then code = AppSource_formError(m.repoError.code)
        ' A source that cannot be loaded is not kept.
        svc = Analo_Profiles_services(m.global)
        svc.store.source.clear()
        node.saveResult = { ok: false, error: code }
    end if
end sub

sub onSourceSaved()
    if m.profile <> invalid then
        resetStack(AppFlow_startStack(m.profile))
    else
        AppNav_reset(m.nav, "picker", { startup: true })
        showTop()
    end if
end sub

' ---- home ---------------------------------------------------------------------------------------------------------------

sub refreshHome(node as object)
    svc = Analo_Profiles_services(m.global)
    pid = m.profile.id
    m.favorites = svc.store.favorites.get(pid)
    progress = svc.store.progress.list(pid)
    if AppFlow_needsVodMetadata(m.favorites, progress) then
        catWant("movies")
        catWant("series")
    end if
    wanted = []
    for each id in m.favorites
        wanted.Push(id)
    end for
    for each r in progress
        wanted.Push(r.contentId)
    end for
    catalog = AppFlow_homeCatalog(wanted, liveData(), vodData("movies"), vodData("series"))
    ' Authorization before the data reaches the screen: records and favorites of content the profile may not see are dropped.
    compiled = Analo_Authorization_compile(m.profile, m.policy)
    visibleProgress = []
    for each r in progress
        if Analo_Authorization_canAccessCompiled(compiled, r.contentId) then visibleProgress.Push(r)
    end for
    visibleFavorites = []
    for each id in m.favorites
        if Analo_Authorization_canAccessCompiled(compiled, id) then visibleFavorites.Push(id)
    end for
    node.profile = { id: m.profile.id, role: m.profile.role, startScreen: m.profile.startScreen }
    node.policy = m.policy
    node.catalog = catalog
    node.progress = visibleProgress
    node.favorites = visibleFavorites
    extras = []
    for each e in AppFlow_homeExtras(m.profile)
        extras.Push({ id: e.id, text: AnaloUi_tr(e.textKey) })
    end for
    node.extraDestinations = extras
end sub

sub onHomePlay()
    node = m.screens["home"]
    if node = invalid then return
    req = node.playRequested
    item = req.item
    if item.kind = "live" then
        m.liveSelection = invalid
        selectLiveChannel(item.id)
        navigateTo("live")
    else if item.kind = "series" then
        pushScreen("detail", { kind: "series", item: { id: item.id, title: item.title, year: invalid, artwork: item.posterUrl } })
    else
        startPlayback({ id: item.id, title: item.title, seriesId: "" }, false)
    end if
end sub

sub onHomeRemove()
    node = m.screens["home"]
    if node = invalid then return
    id = node.removeRequested
    svc = Analo_Profiles_services(m.global)
    rec = svc.store.progress.get(m.profile.id, id)
    hidden = Analo_Home_hideRecord(rec)
    if hidden <> invalid then svc.store.progress.put(m.profile.id, hidden)
end sub

' ---- live ----------------------------------------------------------------------------------------------------------------

sub refreshLive(node as object)
    cats = liveData()
    sig = liveSignature(cats)
    node.profileId = m.profile.id
    node.profileName = m.profile.name
    node.isAdministrator = isAdministrator()
    node.favorites = m.favorites
    node.loading = false
    ' Navigation destinations of the quick menu (no guide on Roku yet).
    dests = []
    for each id in AppFlow_liveMenuIds(m.profile)
        dests.Push({ id: id, text: liveMenuText(id) })
    end for
    node.findNode("menu").destinations = dests
    if m.liveSelection = invalid then m.liveSelection = loadLiveSelection(m.profile.id)
    if sig <> m.lastLiveSignature then
        m.lastLiveSignature = sig
        if m.liveSelection <> invalid then node.initialSelection = m.liveSelection
        node.categories = cats
    end if
end sub

function liveMenuText(id as string) as string
    if id = "home" then return AnaloUi_tr("app_home")
    if id = "movies" then return AnaloUi_tr("menu_movies")
    if id = "series" then return AnaloUi_tr("menu_series")
    if id = "settings" then return AnaloUi_tr("nav_settings")
    return AnaloUi_tr("nav_live_tv")
end function

function liveSignature(cats as object) as string
    n = 0
    for each c in cats
        n = n + c.channels.Count()
    end for
    return Str(cats.Count()).Trim() + "/" + Str(n).Trim()
end function

' Authorized live data (computed on demand from the caches; the screen never sees an unauthorized item).
function liveData() as object
    return AppFlow_liveCategories(m.profile, m.policy, m.cat.live.cats, m.cat.live.items)
end function

function vodData(section as string) as object
    return AppFlow_vodCategories(m.profile, m.policy, m.cat[section].cats, m.cat[section].items)
end function

sub selectLiveChannel(channelId as string)
    for each c in liveData()
        for each ch in c.channels
            if ch.id = channelId then
                m.liveSelection = { categoryId: c.id, channelId: channelId, lastByCategory: {} }
                m.lastLiveSignature = ""
                return
            end if
        end for
    end for
end sub

sub onLiveSettled()
    node = m.screens["live"]
    if node = invalid then return
    s = node.settled
    m.liveSelection = s
    saveLiveSelection(m.profile.id, s)
end sub

sub onLiveUrlRequest()
    node = m.screens["live"]
    if node = invalid then return
    r = node.urlRequest
    ' Authorization again right before playback (AGENTS.md).
    if not Analo_Authorization_canAccess(m.profile, m.policy, r.channelId) then
        node.urlResult = { reqId: r.reqId, channelId: r.channelId, url: invalid }
        return
    end if
    resolveUrl(r.channelId, { kind: "live", reqId: r.reqId, channelId: r.channelId })
end sub

sub onLiveFavorite()
    node = m.screens["live"]
    if node = invalid then return
    toggleFavorite(node.favoriteToggleRequested.channelId)
    node.favorites = m.favorites
end sub

' Stores the last settled channel per profile ("categoryId|channelId"), in the device-preference section.
function loadLiveSelection(profileId as string) as dynamic
    sec = CreateObject("roRegistrySection", "analo_ui")
    key = "ls_" + profileId
    if not sec.Exists(key) then return invalid
    parts = sec.Read(key).Split("|")
    if parts.Count() < 2 then return invalid
    return { categoryId: parts[0], channelId: parts[1], lastByCategory: {} }
end function

sub saveLiveSelection(profileId as string, s as object)
    if s.categoryId = invalid or s.channelId = invalid then return
    sec = CreateObject("roRegistrySection", "analo_ui")
    sec.Write("ls_" + profileId, s.categoryId + "|" + s.channelId)
    sec.Flush()
end sub

' ---- movies and series -----------------------------------------------------------------------------------------------

sub refreshVod(section as string, node as object)
    cats = vodData(section)
    sig = Str(cats.Count()).Trim()
    n = 0
    for each c in cats
        n = n + c.items.Count()
    end for
    sig = sig + "/" + Str(n).Trim()
    node.profile = { id: m.profile.id, name: m.profile.name, role: m.profile.role }
    if m.lastVodSignature[section] <> sig then
        m.lastVodSignature[section] = sig
        node.categories = cats
    end if
end sub

' ---- favorites -----------------------------------------------------------------------------------------------------------

sub toggleFavorite(contentId as string)
    ' A favorite never grants access; only authorized ids are toggled.
    if not Analo_Authorization_canAccess(m.profile, m.policy, contentId) then return
    svc = Analo_Profiles_services(m.global)
    r = svc.store.favorites.toggle(m.profile.id, contentId)
    if r.ok then m.favorites = svc.store.favorites.get(m.profile.id)
end sub

' ---- detail ------------------------------------------------------------------------------------------------------------------

sub onDetailRequested()
    node = m.screens["detail"]
    if node = invalid then return
    req = node.detailRequested
    if req.kind = "movies" then
        node.detail = { seasons: [], info: {} }
        return
    end if
    svc = Analo_Profiles_services(m.global)
    config = svc.store.source.get()
    request = invalid
    if config <> invalid then request = SeriesDetail_request(config, req.item.id)
    if request = invalid then
        node.loadState = "error"
        return
    end if
    httpSend(request, { kind: "seriesDetail", seriesId: req.item.id })
end sub

sub onSeriesDetailResult(ctx as object, result as object)
    node = m.screens["detail"]
    if node = invalid then return
    if not result.ok then
        node.loadState = "error"
        return
    end if
    svc = Analo_Profiles_services(m.global)
    config = svc.store.source.get()
    mapped = SeriesDetail_map(result.body, config, ctx.seriesId)
    if not mapped.ok then
        node.loadState = "error"
        return
    end if
    ' Episode locators carry credentials: kept in memory here only, never in a field or a log.
    for each id in mapped.locators
        m.locators[id] = mapped.locators[id]
    end for
    node.detail = mapped.detail
end sub

sub onDetailProgress()
    node = m.screens["detail"]
    if node = invalid then return
    node.progressMap = progressMapFor(node.progressRequested.ids)
end sub

function progressMapFor(ids as object) as object
    svc = Analo_Profiles_services(m.global)
    map = {}
    for each id in ids
        rec = svc.store.progress.get(m.profile.id, id)
        if rec <> invalid then map[id] = rec
    end for
    return map
end function

' Returning from the player re-reads progress so the buttons show Resume and the bars update.
sub refreshDetailProgress(node as object)
    ids = []
    if node.item <> invalid then ids.Push(node.item.id)
    for each s in AnaloVod_episodes(node.detail)
        ids.Push(s.id)
    end for
    node.progressMap = progressMapFor(ids)
end sub

sub onDetailFavorite()
    node = m.screens["detail"]
    if node = invalid then return
    toggleFavorite(node.favoriteToggleRequested.id)
    node.isFavorite = Analo_Favorites_contains(m.favorites, node.favoriteToggleRequested.id)
end sub

sub onDetailPlay()
    node = m.screens["detail"]
    if node = invalid then return
    req = node.playRequested
    startPlayback(req.item, req.startOver = true, req.seriesId)
end sub

' ---- playback -----------------------------------------------------------------------------------------------------------------

' item: { id, title, seriesId (episodes) }. Authorization is checked on the item (or its series) before a URL is resolved.
sub startPlayback(item as object, startOver as boolean, seriesId = "" as dynamic)
    gateId = item.id
    if seriesId <> invalid and seriesId <> "" then gateId = seriesId
    if not Analo_Authorization_canAccess(m.profile, m.policy, gateId) then return
    ctx = { kind: "play", id: item.id, title: item.title, startOver: startOver }
    if m.locators.DoesExist(item.id) then
        playResolved(ctx, m.locators[item.id])
    else
        resolveUrl(item.id, ctx)
    end if
end sub

sub playResolved(ctx as object, url as dynamic)
    if url = invalid or url = "" then return
    request = { profileId: m.profile.id, id: ctx.id, url: Demo_streamUrl(url), title: ctx.title, startOver: ctx.startOver }
    pushScreen("player", { request: request })
end sub
