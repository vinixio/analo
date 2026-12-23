' AppScene part: screen factory and signal wiring. Every screen is data in (fields) and signals out; nothing here keeps a
' function inside a node field.

function ensureScreen(nodeId as string) as dynamic
    node = m.screens[nodeId]
    if node <> invalid then return node
    node = createScreen(nodeId)
    if node = invalid then return invalid
    node.visible = false
    m.group.appendChild(node)
    m.screens[nodeId] = node
    return node
end function

function createScreen(nodeId as string) as dynamic
    if nodeId = "welcome" then
        n = CreateObject("roSGNode", "WelcomeScreen")
        n.observeField("done", "onWelcomeDone")
        return n
    else if nodeId = "noSource" then
        n = CreateObject("roSGNode", "NoSourceScreen")
        n.observeField("openSettings", "onNoSourceOpenSettings")
        return n
    else if nodeId = "settings" then
        n = CreateObject("roSGNode", "SettingsScreen")
        n.observeField("gateRequest", "onSettingsGateRequest")
        n.observeField("editSourceRequested", "onEditSource")
        n.observeField("removeSourceRequested", "onRemoveSource")
        n.observeField("languageRequested", "onLanguageRequested")
        n.observeField("backRequested", "onBackSignal")
        return n
    else if nodeId = "sourceForm" then
        n = CreateObject("roSGNode", "SourceForm")
        n.observeField("testRequest", "onSourceTest")
        n.observeField("saveRequest", "onSourceSave")
        n.observeField("sourceSaved", "onSourceSaved")
        n.observeField("backRequested", "onBackSignal")
        return n
    else if nodeId = "picker" then
        n = CreateObject("roSGNode", "ProfilePicker")
        n.observeField("profileSelected", "onProfileSelected")
        n.observeField("manageToggled", "onManageToggled")
        n.observeField("backRequested", "onBackSignal")
        return n
    else if nodeId = "manager" then
        n = CreateObject("roSGNode", "ProfileManager")
        n.observeField("closed", "onManagerClosed")
        n.observeField("profilesChanged", "onProfilesChanged")
        return n
    else if nodeId = "home" then
        n = CreateObject("roSGNode", "HomeScreen")
        n.observeField("navigate", "onHomeNavigate")
        n.observeField("playRequested", "onHomePlay")
        n.observeField("removeRequested", "onHomeRemove")
        return n
    else if nodeId = "live" then
        n = CreateObject("roSGNode", "LiveScreen")
        n.observeField("exitRequested", "onLiveExit")
        n.observeField("menuAction", "onLiveMenu")
        n.observeField("settled", "onLiveSettled")
        n.observeField("urlRequest", "onLiveUrlRequest")
        n.observeField("favoriteToggleRequested", "onLiveFavorite")
        return n
    else if nodeId = "movies" or nodeId = "series" then
        n = CreateObject("roSGNode", "VodBrowseScreen")
        n.kind = nodeId
        n.observeField("itemSelected", "onVodSelected")
        n.observeField("backRequested", "onBackSignal")
        return n
    else if nodeId = "detail" then
        return createDetail()
    else if nodeId = "player" then
        return createPlayer()
    else if Right(nodeId, 6) = "Status" then
        n = CreateObject("roSGNode", "StatusScreen")
        n.observeField("actionRequested", "onStatusAction")
        n.observeField("backRequested", "onBackSignal")
        return n
    end if
    return invalid
end function

' Fills a screen with current data every time it is shown.
sub prepareScreen(nodeId as string, node as object)
    if nodeId = "noSource" then
        ' Nobody has chosen a profile yet: the gate (PIN when set) decides who may open Settings.
        node.isAdministrator = true
    else if nodeId = "settings" then
        node.versionText = appVersionText()
        node.language = m.language
        node.isAdministrator = isAdministrator()
        node.current = currentSourceDescription()
    else if nodeId = "sourceForm" then
        node.current = currentSourceDescription()
    else if nodeId = "picker" then
        reloadPicker(node)
    else if nodeId = "manager" then
        if m.profile <> invalid then node.activeId = m.profile.id
        node.begin = true
    else if nodeId = "home" then
        refreshHome(node)
    else if nodeId = "live" then
        refreshLive(node)
    else if nodeId = "movies" or nodeId = "series" then
        refreshVod(nodeId, node)
    else if nodeId = "detail" then
        refreshDetailProgress(node)
    else if Right(nodeId, 6) = "Status" then
        refreshStatus(Left(nodeId, Len(nodeId) - 6), node)
    end if
end sub

function appVersionText() as string
    ai = CreateObject("roAppInfo")
    if ai <> invalid then return ai.GetVersion()
    return ""
end function

function isAdministrator() as boolean
    if m.profile = invalid then return true
    return m.profile.role = "Administrator"
end function

function currentSourceDescription() as dynamic
    svc = Analo_Profiles_services(m.global)
    return AppSource_describe(svc.store.source.get())
end function

' ---- screen signals ------------------------------------------------------------------------------------------------

sub onBackSignal()
    handleBack()
end sub

sub onWelcomeDone()
    if m.top.welcomeDone then return
    m.top.welcomeDone = true
    startFlow()
end sub

sub onNoSourceOpenSettings()
    requestGate("openSettings", { next: "settings" })
end sub

sub onStatusAction()
    node = currentNode()
    section = AppNav_topId(m.nav)
    if m.repoState = "error" then
        retryCatalog()
    else
        handleBack()
    end if
end sub

sub onHomeNavigate()
    node = m.screens["home"]
    if node = invalid then return
    navigateTo(node.navigate)
end sub

' Hub navigation. Revisiting a screen already on the stack drops what is above it.
sub navigateTo(id as string)
    if id = "live" or id = "movies" or id = "series" or id = "home" then
        if id = "movies" or id = "series" then catWant(id)
        pushScreen(id)
    else if id = "settings" then
        if isAdministrator() then pushScreen("settings")
    else if id = "profiles" then
        pushScreen("picker", { startup: false })
    end if
end sub

sub onLiveMenu()
    node = m.screens["live"]
    if node = invalid then return
    navigateTo(node.menuAction.id)
end sub

sub onLiveExit()
    m.top.exitApp = true
end sub

sub onVodSelected()
    section = AppNav_topId(m.nav)
    node = m.screens[section]
    if node = invalid then return
    sel = node.itemSelected
    ' The item came from an authorized list; the detail and the player check again.
    pushScreen("detail", { kind: section, item: sel.item })
end sub

sub onProfileSelected()
    node = m.screens["picker"]
    if node = invalid then return
    id = node.profileSelected
    profile = findProfile(id)
    if profile = invalid then return
    if profile.role = "Administrator" then
        requestGate("profile", { profileId: id })
    else
        activateProfile(profile)
    end if
end sub

sub onManageToggled()
    pushScreen("manager")
end sub

sub onManagerClosed()
    popScreen()
end sub

sub onProfilesChanged()
    ' The picker reloads from the store when it is shown again. If the active profile vanished, fall back to the picker.
    if m.profile <> invalid then
        if findProfile(m.profile.id) = invalid then
            m.profile = invalid
            destroyAllScreens()
            AppNav_reset(m.nav, "picker", { startup: true })
            showTop()
        end if
    end if
end sub

' ---- detail and player construction -------------------------------------------------------------------------------------

function createDetail() as dynamic
    params = AppNav_top(m.nav).params
    n = CreateObject("roSGNode", "VodDetailScreen")
    ' Registered before the item is set: setting it makes the screen ask for its data at once.
    m.screens["detail"] = n
    n.observeField("detailRequested", "onDetailRequested")
    n.observeField("progressRequested", "onDetailProgress")
    n.observeField("favoriteToggleRequested", "onDetailFavorite")
    n.observeField("playRequested", "onDetailPlay")
    n.observeField("backRequested", "onBackSignal")
    n.kind = params.kind
    n.profile = { id: m.profile.id, name: m.profile.name, role: m.profile.role }
    n.isFavorite = Analo_Favorites_contains(m.favorites, params.item.id)
    n.item = params.item
    return n
end function

function createPlayer() as dynamic
    params = AppNav_top(m.nav).params
    n = CreateObject("roSGNode", "VodPlayerScreen")
    n.observeField("backRequested", "onBackSignal")
    n.request = params.request
    return n
end function

' ---- status screens ----------------------------------------------------------------------------------------------------

sub refreshStatus(section as string, node as object)
    st = sectionViewState(section)
    node.title = ""
    node.actionText = ""
    if st = "loading" then
        node.message = AnaloUi_tr("app_loading")
        if section = "live" then node.message = AnaloUi_tr("state_loading")
    else if st = "error" then
        node.message = AnaloUi_tr(AppFlow_errorKey(m.repoError))
        node.actionText = AnaloUi_tr("series_retry")
    else
        node.message = emptyMessage(section)
    end if
end sub

function emptyMessage(section as string) as string
    if m.profile <> invalid then
        if Analo_Authorization_isRestricted(m.profile) then return AnaloUi_tr("state_restricted_empty")
    end if
    if section = "movies" then return AnaloUi_tr("movies_empty")
    if section = "series" then return AnaloUi_tr("series_empty")
    return AnaloUi_tr("empty_title")
end function
