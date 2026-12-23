' AppScene: navigation core, key handling and screen switching. Other parts: AppScreens.brs (screen factory and signal
' wiring), AppSession.brs (profiles, gate, language, playback), AppCatalog.brs (repository, caches, HTTP).
' Logic worth testing is pure (source/app); this file is glue and is exercised by tests/app on the host only.

sub init()
    m.nav = AppNav_new()
    m.screens = {}
    m.group = m.top.findNode("screens")
    m.overlays = m.top.findNode("overlays")
    m.trace = []
    m.profile = invalid
    m.policy = { allowed: [], denied: [] }
    m.favorites = []
    m.language = "en"
    m.shownNodeId = ""
    m.lastTraced = ""
    m.exitOpen = false
    m.gate = invalid
    m.gatePending = invalid
    m.gateSeq = 0
    m.exitDialog = invalid
    m.lastLiveSignature = ""
    m.lastVodSignature = {}
    initCatalogState()
    initLanguage()
    ' The dialog and the gate are created after the language is set (their texts are read when they open).
    m.exitDialog = CreateObject("roSGNode", "LiveExitDialog")
    m.exitDialog.observeField("choice", "onExitChoice")
    m.overlays.appendChild(m.exitDialog)
    m.gate = CreateObject("roSGNode", "AdminGate")
    m.gate.id = "gate"
    m.gate.observeField("adminUnlocked", "onGateUnlocked")
    m.gate.observeField("cancelled", "onGateCancelled")
    m.overlays.appendChild(m.gate)
    AppNav_reset(m.nav, "welcome")
    showTop()
end sub

' ---- language ------------------------------------------------------------------------------------------------------

sub initLanguage()
    code = AnaloApp_languageGet()
    if code = invalid then
        locale = AnaloLocale_pick(CreateObject("roDeviceInfo").GetCurrentLocale())
        code = "en"
        if locale = "es_ES" then code = "es"
    end if
    applyLanguage(code)
end sub

' Loads the string table for a language into the shared global (AnaloUi_tr reads it).
sub applyLanguage(code as string)
    m.language = code
    table = AnaloLocale_load(AnaloApp_localeFor(code))
    if m.global.hasField("analoStrings") then
        m.global.analoStrings = table
    else
        m.global.addFields({ analoStrings: table })
    end if
end sub

' ---- keys ----------------------------------------------------------------------------------------------------------

' BACK reaches the scene when the focused screen did not consume it (Home and the status screens bubble it).
function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return key = "back" and m.exitOpen
    if key = "back" then return handleBack()
    return false
end function

function injectKey(key as string) as boolean
    if m.exitOpen then
        if key = "back" then return handleBack()
        if key = "OK" then
            ' The dialog opens with Exit focused; OK there confirms.
            onExitChoice()
            m.exitDialog.choice = "confirm"
            return true
        end if
        return true
    end if
    if m.gatePending <> invalid then return false
    node = currentNode()
    handled = false
    if node <> invalid then handled = callHandleKey(node, key)
    if not handled and key = "back" then handled = handleBack()
    return handled
end function

function callHandleKey(node as object, key as string) as boolean
    if not nodeHasFunction(node) then return false
    return node.callFunc("handleKey", key) = true
end function

' Which screens expose handleKey (declared in their interface).
function nodeHasFunction(node as object) as boolean
    t = node.subtype()
    return t = "HomeScreen" or t = "LiveScreen" or t = "StatusScreen" or t = "VodPlayerScreen" or t = "WelcomeScreen" or t = "ProfilePicker"
end function

function currentNode() as dynamic
    if m.shownNodeId = "" then return invalid
    return m.screens[m.shownNodeId]
end function

function screenNode(id as string) as dynamic
    return m.screens[id]
end function

' The single BACK rule. Returns true when handled.
function handleBack() as boolean
    if m.exitOpen then
        closeExitDialog()
        return true
    end if
    if m.gatePending <> invalid then return true
    top = AppNav_topId(m.nav)
    if top = "welcome" then return false
    if AppNav_back(m.nav) = "pop" then
        popScreen()
    else
        openExitDialog()
    end if
    return true
end function

sub openExitDialog()
    m.exitOpen = true
    m.exitDialog.visible = true
    m.exitDialog.open = true
end sub

sub closeExitDialog()
    m.exitOpen = false
    m.exitDialog.open = false
    m.exitDialog.visible = false
    activateCurrent()
end sub

sub onExitChoice()
    if m.exitDialog.choice = "confirm" then
        m.exitOpen = false
        m.top.exitApp = true
    else if m.exitOpen then
        closeExitDialog()
    end if
end sub

' ---- stack operations -----------------------------------------------------------------------------------------------

sub pushScreen(id as string, params = invalid as dynamic)
    AppNav_push(m.nav, id, params)
    showTop()
end sub

sub popScreen()
    AppNav_pop(m.nav)
    showTop()
end sub

sub resetStack(ids as object)
    AppNav_resetTo(m.nav, ids)
    showTop()
end sub

' Shows the top of the stack: builds its screen node when needed, hides the others, stops what is no longer shown.
sub showTop()
    id = AppNav_topId(m.nav)
    nodeId = chooseNodeId(id)
    ' Screens that must not survive leaving them (their state is per use).
    for each key in m.screens
        if m.screens[key] <> invalid and key <> nodeId then leaveScreen(key)
    end for
    purgeUnusedScreens()
    node = ensureScreen(nodeId)
    if node = invalid then return
    m.shownNodeId = nodeId
    node.visible = true
    prepareScreen(nodeId, node)
    activateCurrent()
    if m.lastTraced <> nodeId then
        m.trace.Push(nodeId)
        m.top.navTrace = m.trace
        m.lastTraced = nodeId
    end if
    m.top.screenName = id
end sub

' Screens whose id is not on the stack are destroyed, except the cheap hubs that keep their focus (home, live while paused is not kept).
sub purgeUnusedScreens()
    onStack = {}
    for each e in m.nav.stack
        onStack[e.id] = true
        onStack[e.id + "Status"] = true
    end for
    for each key in m.screens
        if not onStack.DoesExist(key) then destroyScreen(key)
    end for
end sub

sub leaveScreen(key as string)
    node = m.screens[key]
    if node = invalid then return
    node.visible = false
    if key = "live" then node.active = false
    if key = "home" then node.active = false
end sub

sub destroyScreen(key as string)
    node = m.screens[key]
    if node = invalid then return
    if key = "player" then node.callFunc("stopPlayback")
    if key = "live" then
        node.active = false
        m.lastLiveSignature = ""
    end if
    if m.lastVodSignature.DoesExist(key) then m.lastVodSignature.Delete(key)
    m.group.removeChild(node)
    m.screens.Delete(key)
end sub

sub destroyAllScreens()
    keys = []
    for each key in m.screens
        keys.Push(key)
    end for
    for each key in keys
        destroyScreen(key)
    end for
    m.shownNodeId = ""
end sub

' Gives the focus to the shown screen.
sub activateCurrent()
    node = currentNode()
    if node = invalid then return
    id = m.shownNodeId
    if id = "home" or id = "live" then
        node.active = true
    else if Right(id, 6) = "Status" then
        node.callFunc("activate")
    else
        node.setFocus(true)
    end if
end sub

' The node id for a stack id. Catalog sections show their screen only when there is data; otherwise a status screen.
function chooseNodeId(id as string) as string
    if id = "live" or id = "movies" or id = "series" then
        if sectionViewState(id) <> "ready" then return id + "Status"
    end if
    return id
end function

function debugState() as object
    pid = ""
    if m.profile <> invalid then pid = m.profile.id
    return { stack: AppNav_ids(m.nav), shown: m.shownNodeId, profileId: pid, language: m.language, exitDialogOpen: m.exitOpen, gatePending: m.gatePending <> invalid, favorites: m.favorites.Count(), repoState: m.repoState }
end function
