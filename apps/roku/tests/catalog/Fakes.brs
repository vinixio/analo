' Fakes for the catalog suite: a fake HTTP port (no network), synthetic Xtream panels and M3U playlists, and the
' source/layout/clock ports. All data is synthetic; the credentials below are invented.

function S(n as Dynamic) as String
    return Str(n).Trim()
end function

function Fake_source() as Object
    return { type: "xtream", server: "http://panel.example.test:8080/", username: "demo-user", password: "s3cr3t-pass" }
end function

function Fake_getSource() as Dynamic
    return GetGlobalAA().fakeSource
end function

function Fake_getLayout() as Dynamic
    return GetGlobalAA().fakeLayout
end function

function Fake_now() as Integer
    return GetGlobalAA().fakeNow
end function

' A synthetic panel: catCount categories with perCat live channels each (stream ids are unique and consecutive).
function Fake_panel(catCount as Integer, perCat as Integer) as Object
    cats = []
    streams = {}
    for c = 1 to catCount
        cid = S(c)
        cats.Push({ category_id: cid, category_name: "Category " + cid })
        list = []
        for i = 1 to perCat
            sid = (c - 1) * perCat + i
            list.Push({ num: sid, name: "Channel " + S(sid), stream_id: sid, stream_icon: "https://img.example.test/" + S(sid) + ".png", epg_channel_id: "epg" + S(sid), category_id: cid })
        end for
        streams[cid] = list
    end for
    return { cats: cats, streams: streams, catCount: catCount, perCat: perCat }
end function

' The fake HTTP port. `handler(request)` is replaced per test when needed. Transfers complete one per poll() in the order
' they were started (fifo), which is the strictest case for the scheduler. Every request is recorded (urls are test
' data only; the product code never logs them).
function Fake_http(panel as Dynamic) as Object
    port = {
        panel: panel
        nextId: 1
        pending: []
        requests: []
        cancelled: []
        maxPending: 0
        ignoreCategory: false
        forceStatus: {}
        forceBody: {}
        failFirst: {}
        calls: {}
        playlist: ""
        begin: Fake_begin
        poll: Fake_poll
        cancel: Fake_cancel
        respond: Fake_respond
    }
    return port
end function

function Fake_begin(request as Object) as Integer
    id = m.nextId
    m.nextId = id + 1
    m.pending.Push({ id: id, request: request })
    m.requests.Push(request)
    if m.pending.Count() > m.maxPending then m.maxPending = m.pending.Count()
    return id
end function

sub Fake_cancel(id as Integer)
    keep = []
    for each e in m.pending
        if e.id = id then
            m.cancelled.Push(id)
        else
            keep.Push(e)
        end if
    end for
    m.pending = keep
end sub

function Fake_poll(waitMs as Integer) as Dynamic
    if m.pending.Count() = 0 then return invalid
    e = m.pending.Shift()
    req = e.request
    r = m.respond(req)
    host = Http_redact(req.url)
    if r.status < 200 or r.status >= 300 then return { id: e.id, result: Http_result(r.status, 0, "", "", host) }
    if req.toFile <> invalid then
        WriteAsciiFile(req.toFile, r.body)
        return { id: e.id, result: Http_result(r.status, Len(r.body), "", req.toFile, host) }
    end if
    return { id: e.id, result: Http_result(r.status, Len(r.body), r.body, "", host) }
end function

function Fake_param(url as String, name as String) as String
    re = CreateObject("roRegex", "[?&]" + name + "=([^&]*)", "")
    parts = re.Match(url)
    if parts.Count() < 2 then return ""
    return parts[1]
end function

function Fake_respond(req as Object) as Object
    if m.playlist <> "" and Instr(1, req.url, "player_api.php") = 0 then return { status: 200, body: m.playlist }
    action = Fake_param(req.url, "action")
    cid = Fake_param(req.url, "category_id")
    key = action + "|" + cid
    n = 0
    if m.calls[key] <> invalid then n = m.calls[key]
    m.calls[key] = n + 1
    ' failFirst: { "<action>|<cid>": status } fails that many calls, see Fake_failFirst
    ff = m.failFirst[key]
    if ff <> invalid then
        if ff.left > 0 then
            ff.left = ff.left - 1
            return { status: ff.status, body: "" }
        end if
    end if
    if m.forceStatus[key] <> invalid then return { status: m.forceStatus[key], body: "" }
    if m.forceStatus[action] <> invalid then return { status: m.forceStatus[action], body: "" }
    if m.forceBody[action] <> invalid then return { status: 200, body: m.forceBody[action] }
    p = m.panel
    if action = "get_live_categories" then return { status: 200, body: FormatJson(p.cats) }
    if action = "get_live_streams" then
        if cid = "" or m.ignoreCategory then
            all = []
            for each c in p.cats
                for each s in p.streams[c.category_id]
                    all.Push(s)
                end for
            end for
            return { status: 200, body: FormatJson(all) }
        end if
        list = p.streams[cid]
        if list = invalid then list = []
        return { status: 200, body: FormatJson(list) }
    end if
    if action = "get_vod_categories" then return { status: 200, body: FormatJson([{ category_id: "7", category_name: "Movies A" }]) }
    if action = "get_vod_streams" then
        return { status: 200, body: FormatJson([{ name: "Film One", stream_id: 9001, category_id: "7", container_extension: "mkv", year: "1999", duration_secs: 3600 }]) }
    end if
    return { status: 404, body: "" }
end function

sub Fake_failFirst(http as Object, action as String, cid as String, status as Integer, count as Integer)
    http.failFirst[action + "|" + cid] = { status: status, left: count }
end sub

' Wires a catalog core to the fakes. overrides are config overrides (snapshotDir is always redirected to tmp:/).
function Fake_core(http as Object, overrides as Dynamic, layout as Dynamic) as Object
    ga = GetGlobalAA()
    ga.fakeLayout = layout
    if ga.fakeNow = invalid then ga.fakeNow = 1700000000
    cfg = { snapshotDir: "tmp:/analotest_" }
    if overrides <> invalid then
        for each k in overrides
            cfg[k] = overrides[k]
        end for
    end if
    core = Catalog_create(cfg)
    core.fakePorts = { source: { get: Fake_getSource }, http: http, layout: { get: Fake_getLayout }, nowSec: Fake_now }
    return core
end function

sub Fake_start(core as Object)
    if core.cfg.keepCache <> true then Fake_clean()
    core.load(core.fakePorts)
end sub

' Pumps until idle. Returns the number of pump calls (a guard against a scheduler that never finishes).
function Fake_drain(core as Object) as Integer
    n = 0
    while core.pump(1)
        n = n + 1
        if n > 200000 then return n
    end while
    return n
end function

sub Fake_clean()
    fs = CreateObject("roFileSystem")
    for each k in ["live", "movies", "series"]
        fs.Delete("tmp:/analotest_analo_catalog_" + k + ".snap")
    end for
end sub

function Fake_ids(list as Object) as Object
    out = []
    for each x in list
        out.Push(x.id)
    end for
    return out
end function

function Fake_m3u(groups as Integer, perGroup as Integer) as String
    lines = ["#EXTM3U"]
    n = 0
    for g = 1 to groups
        for i = 1 to perGroup
            n = n + 1
            lines.Push("#EXTINF:-1 tvg-id=" + Chr(34) + "ch" + S(n) + Chr(34) + " tvg-chno=" + Chr(34) + S(n) + Chr(34) + " tvg-logo=" + Chr(34) + "https://img.example.test/" + S(n) + ".png" + Chr(34) + " group-title=" + Chr(34) + "Group " + S(g) + Chr(34) + ",Channel " + S(n))
            lines.Push("https://stream.example.test/u/p/" + S(n) + ".m3u8")
        end for
    end for
    lines.Push("")
    return lines.Join(Chr(10))
end function
