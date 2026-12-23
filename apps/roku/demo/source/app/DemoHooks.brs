' Demo hooks, DEMO BUILD. Simulator only (scripts/build-demo.mjs copies this over source/app/DemoHooks.brs, sets
' bs_const DEMO_MODE=true and adds the demo catalog component plus synthetic data from tests/fixtures). Never part of a
' release package. Nothing here talks to a network: every answer comes from the fixtures packaged under pkg:/demo/data.

function Demo_enabled() as boolean
    return true
end function

function Demo_createCatalog() as dynamic
    return CreateObject("roSGNode", "DemoCatalog")
end function

function Demo_fetch(request as object) as dynamic
    return DemoPort_answer(request)
end function

' The synthetic source seeded when none is stored (host is reserved, nothing resolves it).
function Demo_seedSource() as dynamic
    return { type: "xtream", server: "http://demo.analo.invalid", username: "demo", password: "demo" }
end function

' Optional manifest key demo_stream_url: every stream resolves to that URL so playback can be tried in a simulator.
function Demo_streamUrl(url as dynamic) as dynamic
    ai = CreateObject("roAppInfo")
    if ai <> invalid then
        override = ai.GetValue("demo_stream_url")
        if override <> invalid and override <> "" then return override
    end if
    return url
end function

function DemoPort_read(name as string) as string
    text = ReadAsciiFile("pkg:/demo/data/" + name)
    if text = invalid then return "[]"
    return text
end function

function DemoPort_param(url as string, name as string) as string
    re = CreateObject("roRegex", "[?&]" + name + "=([^&]*)", "")
    parts = re.Match(url)
    if parts.Count() < 2 then return ""
    return parts[1]
end function

' The body for a request URL, or "" for an unknown one. Streams are filtered by category_id like a real panel.
function DemoPort_body(url as string) as string
    action = DemoPort_param(url, "action")
    cid = DemoPort_param(url, "category_id")
    if action = "" and Instr(1, url, "player_api.php") > 0 then return "{" + Chr(34) + "user_info" + Chr(34) + ":{" + Chr(34) + "auth" + Chr(34) + ":1}}"
    if action = "get_live_categories" then return DemoPort_read("xtream_live_categories.json")
    if action = "get_vod_categories" then return DemoPort_read("xtream_vod_categories.json")
    if action = "get_series_categories" then return DemoPort_read("xtream_series_categories.json")
    if action = "get_series_info" then return DemoPort_read("xtream_series_info.json")
    file = ""
    if action = "get_live_streams" then file = "xtream_live_streams.json"
    if action = "get_vod_streams" then file = "xtream_vod_streams.json"
    if action = "get_series" then file = "xtream_series.json"
    if file = "" then
        if Instr(1, url, "player_api.php") = 0 then return "#EXTM3U" + Chr(10)
        return ""
    end if
    text = DemoPort_read(file)
    if cid = "" then return text
    list = ParseJson(text)
    out = []
    if list <> invalid then
        for each e in list
            if Type(e) = "roAssociativeArray" then
                v = e.category_id
                if v <> invalid then
                    if Type(v) = "roString" or Type(v) = "String" then
                        if v = cid then out.Push(e)
                    else if Str(v).Trim() = cid then
                        out.Push(e)
                    end if
                end if
            end if
        end for
    end if
    return FormatJson(out)
end function

function DemoPort_result(request as object, body as string) as object
    host = Http_redact(request.url)
    if body = "" then return Http_result(404, 0, "", "", host)
    if request.toFile <> invalid then
        WriteAsciiFile(request.toFile, body)
        return Http_result(200, Len(body), "", request.toFile, host)
    end if
    return Http_result(200, Len(body), body, "", host)
end function

' A host named fail.analo.invalid answers 401 to everything, so the error and retry states can be exercised.
function DemoPort_answer(request as object) as object
    if Instr(1, request.url, "fail.analo.invalid") > 0 then return Http_result(401, 0, "", "", Http_redact(request.url))
    return DemoPort_result(request, DemoPort_body(request.url))
end function

' The HTTP port contract of HttpCore.brs (begin / poll / cancel) served from the fixtures.
function DemoPort_create() as object
    port = { pending: [], nextId: 1 }
    port.begin = function(request as object) as integer
        id = m.nextId
        m.nextId = m.nextId + 1
        m.pending.Push({ id: id, request: request })
        return id
    end function
    port.poll = function(waitMs as integer) as dynamic
        if m.pending.Count() = 0 then return invalid
        e = m.pending.Shift()
        return { id: e.id, result: DemoPort_answer(e.request) }
    end function
    port.cancel = sub(id as integer)
        keep = []
        for each e in m.pending
            if e.id <> id then keep.Push(e)
        end for
        m.pending = keep
    end sub
    return port
end function
