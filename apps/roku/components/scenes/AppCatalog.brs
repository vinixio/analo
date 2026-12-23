' AppScene part: the catalog repository client, its caches, stream URL resolution and HTTP. The repository is a Task on a
' device (components/net/CatalogRepository) and, in the simulator-only demo build, an inline node with the same fields.
' The scene never looks at a URL: it asks the repository to resolve a content id after the authorization check.

sub initCatalogState()
    m.repo = invalid
    m.repoInline = false
    m.repoState = "idle"
    m.repoError = invalid
    m.repoStarted = false
    m.pendingSave = false
    m.locators = CreateObject("roAssociativeArray")
    m.locators.setModeCaseSensitive()
    m.cmdQueue = []
    m.draining = false
    m.reqSeq = 0
    m.pendingResolve = {}
    m.httpSeq = 0
    m.httpCtx = {}
    m.httpTasks = {}
    m.loadTries = 0
    resetCatalogCache()
end sub

sub resetCatalogCache()
    m.cat = {
        live: newSectionCache()
        movies: newSectionCache()
        series: newSectionCache()
    }
    m.catWanted = { live: true, movies: false, series: false }
    m.repoState = "idle"
    m.repoError = invalid
    m.repoStarted = false
    m.lastLiveSignature = ""
    m.lastVodSignature = {}
    m.locators = CreateObject("roAssociativeArray")
    m.locators.setModeCaseSensitive()
end sub

function newSectionCache() as object
    items = CreateObject("roAssociativeArray")
    items.setModeCaseSensitive()
    counts = CreateObject("roAssociativeArray")
    counts.setModeCaseSensitive()
    requested = CreateObject("roAssociativeArray")
    requested.setModeCaseSensitive()
    return { cats: [], items: items, counts: counts, requested: requested, known: false, ensured: false }
end function

' ---- repository ----------------------------------------------------------------------------------------------------

sub createRepo()
    repo = invalid
#if DEMO_MODE
    repo = Demo_createCatalog()
#end if
    if repo = invalid then
        repo = CreateObject("roSGNode", "CatalogRepository")
        repo.control = "RUN"
        m.repoInline = false
    else
        m.repoInline = true
    end if
    repo.observeField("state", "onRepoState")
    repo.observeField("categories", "onRepoCategories")
    repo.observeField("items", "onRepoItems")
    repo.observeField("resolved", "onRepoResolved")
    repo.observeField("changed", "onRepoChanged")
    m.repo = repo
end sub

' Loads the saved source (idempotent while a load is under way).
sub startCatalog()
    if m.repo = invalid then createRepo()
    if m.repoStarted then return
    m.repoStarted = true
    m.repoState = "loading"
    m.repoError = invalid
    sendRepo({ op: "load" })
    if not m.repoInline then startLoadRetry()
end sub

sub retryCatalog()
    m.repoStarted = false
    m.repoState = "idle"
    startCatalog()
    ' Sections wanted earlier are asked for again once the load is under way.
    for each section in ["movies", "series"]
        if m.catWanted[section] then m.cat[section].ensured = false
    end for
end sub

' A Task starts asynchronously and can miss a command sent right after RUN: resend load until it reports progress.
sub startLoadRetry()
    if m.retryTimer = invalid then
        m.retryTimer = CreateObject("roSGNode", "Timer")
        m.retryTimer.duration = 1
        m.retryTimer.repeat = true
        m.retryTimer.observeField("fire", "onLoadRetry")
    end if
    m.loadTries = 0
    m.retryTimer.control = "start"
end sub

sub onLoadRetry()
    m.loadTries = m.loadTries + 1
    if m.repo.state <> "idle" or m.loadTries > 5 then
        m.retryTimer.control = "stop"
        return
    end if
    m.repo.command = { op: "load" }
end sub

' Commands are queued and sent one at a time so a handler that asks for more never re-enters the repository.
sub sendRepo(cmd as object)
    m.cmdQueue.Push(cmd)
    if m.draining then return
    m.draining = true
    while m.cmdQueue.Count() > 0
        cmd = m.cmdQueue.Shift()
        m.repo.command = cmd
    end while
    m.draining = false
end sub

' Marks a section as needed (movies and series load only when asked for).
sub catWant(section as string)
    if m.cat[section] = invalid then return
    ' Asking again for a section already wanted would loop (every answer refreshes the screen, which wants it again).
    if m.catWanted[section] then return
    m.catWanted[section] = true
    if m.repo = invalid or m.repoState <> "ready" then return
    askSection(section)
end sub

sub askSection(section as string)
    c = m.cat[section]
    if section <> "live" and not c.ensured then
        c.ensured = true
        sendRepo({ op: "ensure", section: section })
    end if
    m.reqSeq = m.reqSeq + 1
    sendRepo({ op: "categories", reqId: m.reqSeq, section: section })
end sub

sub onRepoState()
    m.repoState = m.repo.state
    m.repoError = m.repo.error
    if m.repoState = "ready" then
        if m.retryTimer <> invalid then m.retryTimer.control = "stop"
        for each section in ["live", "movies", "series"]
            if m.catWanted[section] then askSection(section)
        end for
    end if
    finishPendingSave()
    scheduleApply()
end sub

sub onRepoChanged()
    if m.repoState <> "ready" then return
    for each section in ["live", "movies", "series"]
        if m.catWanted[section] then
            m.reqSeq = m.reqSeq + 1
            sendRepo({ op: "categories", reqId: m.reqSeq, section: section })
        end if
    end for
end sub

sub onRepoCategories()
    r = m.repo.categories
    if r = invalid then return
    c = m.cat[r.section]
    if c = invalid then return
    c.cats = r.list
    c.known = true
    for each x in r.list
        if x.itemCount >= 0 then
            if c.counts[x.id] = invalid or c.counts[x.id] <> x.itemCount then
                sendRepo({ op: "items", section: r.section, id: x.id, reqId: 0 })
            end if
        else if not x.failed and r.section <> "live" and c.requested[x.id] <> true then
            c.requested[x.id] = true
            sendRepo({ op: "request", section: r.section, id: x.id })
        end if
    end for
    scheduleApply()
end sub

sub onRepoItems()
    r = m.repo.items
    if r = invalid then return
    c = m.cat[r.section]
    if c = invalid then return
    c.items[r.id] = r.list
    c.counts[r.id] = r.list.Count()
    scheduleApply()
end sub

' ---- applying data to the shown screen -------------------------------------------------------------------------------------

sub scheduleApply()
    if m.repoInline then
        applyData()
        return
    end if
    if m.applyTimer = invalid then
        m.applyTimer = CreateObject("roSGNode", "Timer")
        m.applyTimer.duration = 0.4
        m.applyTimer.repeat = false
        m.applyTimer.observeField("fire", "onApplyTimer")
    end if
    m.applyTimer.control = "stop"
    m.applyTimer.control = "start"
end sub

sub onApplyTimer()
    applyData()
end sub

sub applyData()
    if m.profile = invalid then return
    top = AppNav_topId(m.nav)
    if top = "welcome" or top = "" then return
    nodeId = chooseNodeId(top)
    if nodeId <> m.shownNodeId then
        showTop()
    else
        node = currentNode()
        if node <> invalid and (top = "live" or top = "movies" or top = "series" or top = "home") then prepareScreen(nodeId, node)
        if node <> invalid and Right(nodeId, 6) = "Status" then refreshStatus(top, node)
    end if
end sub

' "loading" | "error" | "empty" | "ready" for a section, from the authorized data only.
function sectionViewState(section as string) as string
    if m.profile = invalid then return "loading"
    c = m.cat[section]
    hasData = false
    if section = "live" then
        hasData = liveData().Count() > 0
    else
        hasData = vodData(section).Count() > 0
    end if
    pending = not c.known
    for each x in c.cats
        if x.itemCount < 0 and not x.failed then pending = true
    end for
    if m.repoState = "ready" and not m.catWanted[section] then pending = true
    return AppFlow_viewState(m.repoState, hasData, pending)
end function

' ---- stream URLs ---------------------------------------------------------------------------------------------------------------

' Asks the repository for the URL of an authorized content id; the answer arrives through onRepoResolved.
sub resolveUrl(contentId as string, ctx as object)
    m.reqSeq = m.reqSeq + 1
    m.pendingResolve[Str(m.reqSeq).Trim()] = ctx
    sendRepo({ op: "resolve", reqId: m.reqSeq, contentId: contentId })
end sub

sub onRepoResolved()
    r = m.repo.resolved
    if r = invalid then return
    key = Str(r.reqId).Trim()
    ctx = m.pendingResolve[key]
    if ctx = invalid then return
    m.pendingResolve.Delete(key)
    if ctx.kind = "live" then
        node = m.screens["live"]
        if node <> invalid then node.urlResult = { reqId: ctx.reqId, channelId: ctx.channelId, url: Demo_streamUrl(r.url) }
    else if ctx.kind = "play" then
        playResolved(ctx, r.url)
    end if
end sub

' ---- HTTP (source probe, series detail) -----------------------------------------------------------------------------------------

sub httpSend(request as object, ctx as object)
#if DEMO_MODE
    demoResult = Demo_fetch(request)
    if demoResult <> invalid then
        handleHttp(ctx, demoResult)
        return
    end if
#end if
    m.httpSeq = m.httpSeq + 1
    task = CreateObject("roSGNode", "HttpTask")
    task.id = "http" + Str(m.httpSeq).Trim()
    m.httpCtx[task.id] = ctx
    m.httpTasks[task.id] = task
    task.observeField("response", "onHttpResponse")
    task.request = request
    task.control = "RUN"
end sub

sub onHttpResponse(event as object)
    node = event.getRoSGNode()
    id = node.id
    ctx = m.httpCtx[id]
    m.httpCtx.Delete(id)
    m.httpTasks.Delete(id)
    if ctx = invalid then return
    handleHttp(ctx, event.getData())
end sub

sub handleHttp(ctx as object, result as object)
    if ctx.kind = "probe" then
        onProbeResult(ctx, result)
    else if ctx.kind = "seriesDetail" then
        onSeriesDetailResult(ctx, result)
    end if
end sub
