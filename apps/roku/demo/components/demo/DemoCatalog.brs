' DemoCatalog (demo build only): CatalogCore driven inline against the fixture port. Same answers as CatalogRepository.

sub init()
    m.core = Catalog_create({ snapshotDir: "tmp:/analo_demo_", refreshStale: false })
    m.http = DemoPort_create()
end sub

' The stored source (the demo build seeds a synthetic one). Never printed.
function DemoCatalog_getSource() as dynamic
    return AnaloStore_open(AnaloStore_createRegistryAdapter()).source.get()
end function

function DemoCatalog_getLayout() as dynamic
    return invalid
end function

function DemoCatalog_nowSec() as integer
    return CreateObject("roDateTime").AsSeconds()
end function

sub onCommand()
    cmd = m.top.command
    if cmd = invalid then return
    core = m.core
    op = cmd.op
    if op = "load" then
        core.load({ source: { get: DemoCatalog_getSource }, http: m.http, layout: { get: DemoCatalog_getLayout }, nowSec: DemoCatalog_nowSec })
    else if op = "refresh" then
        core.refresh()
    else if op = "ensure" then
        core.ensureSection(cmd.section)
    else if op = "request" then
        core.request(cmd.section, cmd.id)
    else if op = "categories" then
        m.top.categories = { reqId: cmd.reqId, section: cmd.section, list: core.categories(cmd.section) }
        return
    else if op = "items" then
        m.top.items = { reqId: cmd.reqId, section: cmd.section, id: cmd.id, list: core.items(cmd.section, cmd.id) }
        return
    else if op = "resolve" then
        m.top.resolved = { reqId: cmd.reqId, contentId: cmd.contentId, url: core.resolveUrl(cmd.contentId) }
        return
    end if
    n = 0
    while core.pump(1)
        n = n + 1
        if n > 100000 then exit while
    end while
    publish()
end sub

sub publish()
    core = m.core
    top = m.top
    top.error = core.error
    top.stale = core.isStale()
    top.progress = core.progress()
    top.memory = core.memory()
    top.state = core.state
    top.changed = top.changed + 1
end sub
