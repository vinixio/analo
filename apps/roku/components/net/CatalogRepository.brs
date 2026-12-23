' CatalogRepository: Task wrapper around source/catalog/CatalogCore.brs. See CatalogRepository.xml for the protocol.
' Everything runs on the Task thread: HTTP (up to two transfers at once), JSON parsing, mapping, snapshot IO. The UI
' thread only receives small answers (category summaries, one category's items, one URL).

sub init()
    m.top.functionName = "runTask"
end sub

sub runTask()
    ga = GetGlobalAA()
    ga.core = Catalog_create(m.top.config)
    ga.layout = invalid
    ga.top = m.top
    ga.lastPublish = 0
    ga.clock = CreateObject("roTimespan")
    port = Http_createDevicePort()
    port.nodeEventHandler = Repo_onNodeEvent
    ga.http = port
    m.top.observeField("command", port.msgPort)
    core = ga.core
    while true
        busy = core.pump(250)
        Repo_publish(false)
        if not busy then
            ' Idle: block until a command (or nothing for a second) so the thread does not spin.
            port.poll(1000)
        end if
    end while
end sub

sub Repo_onNodeEvent(msg as Object)
    if msg.getField() <> "command" then return
    cmd = msg.getData()
    if cmd = invalid then return
    Repo_handle(cmd)
end sub

sub Repo_handle(cmd as Object)
    ga = GetGlobalAA()
    core = ga.core
    top = ga.top
    op = cmd.op
    if op = "load" then
        if cmd.layoutJson <> invalid then ga.layout = CatalogLayout_fromJson(cmd.layoutJson)
        core.load({ source: { get: Repo_getSource }, http: ga.http, layout: { get: Repo_getLayout }, nowSec: Repo_nowSec })
        Repo_publish(true)
    else if op = "refresh" then
        core.refresh()
    else if op = "layout" then
        layout = CatalogLayout_fromJson(cmd.layoutJson)
        if layout <> invalid then
            ga.layout = layout
            core.setLayout(layout)
            top.changed = top.changed + 1
        end if
    else if op = "ensure" then
        core.ensureSection(cmd.section)
    else if op = "request" then
        core.request(cmd.section, cmd.id)
    else if op = "categories" then
        top.categories = { reqId: cmd.reqId, section: cmd.section, list: core.categories(cmd.section) }
    else if op = "items" then
        top.items = { reqId: cmd.reqId, section: cmd.section, id: cmd.id, list: core.items(cmd.section, cmd.id) }
    else if op = "resolve" then
        ' Secret-bearing: the caller must have passed the authorization check for the active profile.
        top.resolved = { reqId: cmd.reqId, contentId: cmd.contentId, url: core.resolveUrl(cmd.contentId) }
    end if
end sub

' Publishes state and progress. Throttled to about every 400 ms unless forced.
sub Repo_publish(force as Boolean)
    ga = GetGlobalAA()
    now = ga.clock.TotalMilliseconds()
    if not force and now - ga.lastPublish < 400 then return
    ga.lastPublish = now
    core = ga.core
    top = ga.top
    if top.state <> core.state then top.state = core.state
    if core.error <> invalid then top.error = core.error
    stale = core.isStale()
    if top.stale <> stale then top.stale = stale
    p = core.progress()
    if top.progress = invalid or top.progress.loaded <> p.loaded or top.progress.pending <> p.pending or top.progress.items <> p.items then
        top.progress = p
        top.memory = core.memory()
        top.changed = top.changed + 1
    end if
end sub

' ---- ports ------------------------------------------------------------------------------------------------------------

function Repo_getSource() as Dynamic
    store = AnaloStore_open(AnaloStore_createRegistryAdapter())
    return store.source.get()
end function

function Repo_getLayout() as Dynamic
    return GetGlobalAA().layout
end function

function Repo_nowSec() as Integer
    return CreateObject("roDateTime").AsSeconds()
end function
