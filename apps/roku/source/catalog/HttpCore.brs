' ANALO networking core: request/response contract, status and error mapping, URL redaction, and the device HTTP
' port over roUrlTransfer. Plain BrightScript with no SceneGraph, so a Task can run it and the host tests can drive
' it through a fake port.
'
' HTTP PORT (the seam used by HttpTask, CatalogRepository and the tests). An object with:
'     begin(request) as Integer        starts a transfer, returns its id
'     poll(waitMs as Integer) as Dynamic   waits up to waitMs; returns { id, result } for one finished (or timed out,
'                                       or too large) transfer, or invalid when nothing finished in that time
'     cancel(id as Integer)            stops a transfer and forgets it; its result is never delivered
'
' request:  { url, headers (optional AA), timeoutMs, maxBytes, toFile (optional path, e.g. "tmp:/analo_x.tmp") }
'           The url may carry credentials. It is never logged, never copied into a result and never put in an error.
' result:   { ok as Boolean, status as Integer (HTTP status, or a negative transport error), code as String (see
'             Http_codes), localeKey as String, bytes as Integer, body as String ("" when toFile), file as String
'             ("" when in memory), host as String (scheme://host[:port] only) }
'
' What is NOT verifiable without a device: real certificate validation against common:/certs/ca-bundle.crt,
' redirect behavior, gzip, the stall detection (SetMinimumTransferRate), transfer speed, and memory.

' Machine-readable error enum. Every non-ok code has a locale key. Keys reuse the Android string names so the UI
' stream does not need new strings: error_network, error_unauthorized, error_malformed, error_invalid_config,
' error_empty (see Http_localeKey).
function Http_codes() as Object
    return {
        ok: "ok"
        badRequest: "badRequest"
        unauthorized: "unauthorized"
        forbidden: "forbidden"
        notFound: "notFound"
        timeout: "timeout"
        tooManyRequests: "tooManyRequests"
        server: "server"
        network: "network"
        tls: "tls"
        tooLarge: "tooLarge"
        malformed: "malformed"
        invalidConfig: "invalidConfig"
        empty: "empty"
        cancelled: "cancelled"
        unknown: "unknown"
    }
end function

' Locale key for a code. Fine-grained codes collapse to the coarse Android messages: the user cannot act on the
' difference between a DNS failure and a reset connection; the code stays available for diagnostics.
function Http_localeKey(code as String) as String
    if code = "ok" then return ""
    if code = "unauthorized" or code = "forbidden" then return "error_unauthorized"
    if code = "malformed" or code = "tooLarge" then return "error_malformed"
    if code = "invalidConfig" then return "error_invalid_config"
    if code = "empty" then return "error_empty"
    return "error_network"
end function

' Maps what roUrlTransfer reports to a code. `status` is the HTTP status (100 to 599) or the negative libcurl error
' that GetResponseCode returns for a transport failure.
function Http_classify(status as Integer) as String
    if status >= 200 and status < 300 then return "ok"
    if status = 401 then return "unauthorized"
    if status = 403 then return "forbidden"
    if status = 404 or status = 410 then return "notFound"
    if status = 408 then return "timeout"
    if status = 429 then return "tooManyRequests"
    if status >= 400 and status < 500 then return "badRequest"
    if status >= 500 and status < 600 then return "server"
    if status < 0 then
        ' libcurl codes (negated): 28 timed out; 35, 51, 53, 54, 58, 59, 60, 64, 66, 77, 80, 82, 83, 90, 91 TLS.
        c = -status
        if c = 28 then return "timeout"
        if c = 35 or c = 51 or c = 53 or c = 54 or c = 58 or c = 59 or c = 60 or c = 64 or c = 66 or c = 77 or c = 80 or c = 82 or c = 83 or c = 90 or c = 91 then return "tls"
        return "network"
    end if
    return "unknown"
end function

function Http_result(status as Integer, bytes as Integer, body as String, file as String, host as String) as Object
    code = Http_classify(status)
    return { ok: (code = "ok"), status: status, code: code, localeKey: Http_localeKey(code), bytes: bytes, body: body, file: file, host: host }
end function

function Http_failure(code as String, status as Integer, host as String) as Object
    return { ok: false, status: status, code: code, localeKey: Http_localeKey(code), bytes: 0, body: "", file: "", host: host }
end function

' scheme://host[:port] and nothing else: no user info, path, query or fragment. Safe for logs, UI and errors.
function Http_redact(url as Dynamic) as String
    if GetInterface(url, "ifString") = invalid then return "<invalid>"
    re = CreateObject("roRegex", "^(https?)://(?:[^/?#@]*@)?([^/:?#]+)(:[0-9]+)?", "i")
    parts = re.Match(url.Trim())
    if parts.Count() < 3 then return "<invalid>"
    port = ""
    if parts.Count() > 3 then port = parts[3]
    return LCase(parts[1]) + "://" + LCase(parts[2]) + port
end function

' The only logging entry point of the networking layer. Takes a host-only description, never a URL.
sub Http_log(what as String, host as String, code as String)
    print "ANALO net " + what + " " + host + " " + code
end sub

' ---- synchronous helper ---------------------------------------------------------------------------------------------

' Runs one request to completion on `port`. `shouldCancel` (optional) is a function returning Boolean, checked on
' every poll tick. Used by HttpTask; the catalog scheduler drives the port itself so it can keep two in flight.
function Http_fetchSync(port as Object, request as Object, tickMs = 200 as Integer, shouldCancel = invalid as Dynamic) as Object
    host = Http_redact(request.url)
    id = port.begin(request)
    while true
        done = port.poll(tickMs)
        if done <> invalid then
            if done.id = id then return done.result
        end if
        if shouldCancel <> invalid then
            if shouldCancel() then
                port.cancel(id)
                return Http_failure("cancelled", 0, host)
            end if
        end if
    end while
    return Http_failure("unknown", 0, host)
end function

' Parses a result body (in memory or in the result's file) as JSON. Returns { ok, json, code, localeKey }.
' Mirrors Android: an unparsable body is Malformed; a body that parses to something else than expected is the
' caller's decision (Xtream: a non-array is Unauthorized). The file, when there is one, is deleted afterwards.
function Http_readJson(result as Object, maxBytes as Integer) as Object
    text = result.body
    if result.file <> "" then
        text = ReadAsciiFile(result.file)
        CreateObject("roFileSystem").Delete(result.file)
    end if
    if Len(text) = 0 then return { ok: false, json: invalid, code: "unauthorized", localeKey: Http_localeKey("unauthorized") }
    json = ParseJson(text)
    if json = invalid then return { ok: false, json: invalid, code: "malformed", localeKey: Http_localeKey("malformed") }
    return { ok: true, json: json, code: "ok", localeKey: "" }
end function

' ---- device port (roUrlTransfer) --------------------------------------------------------------------------------------

' config (all optional): { caBundle, stallSeconds, minBytesPerSecond, msgPort }
' msgPort lets a Task share its message port so node field events and transfers arrive on one wait().
' `nodeEventHandler`, when set to a function, is called as a method of the port for each roSGNodeEvent received.
function Http_createDevicePort(config = invalid as Dynamic) as Object
    port = {
        msgPort: invalid
        caBundle: "common:/certs/ca-bundle.crt"
        stallSeconds: 30
        minBytesPerSecond: 256
        nextId: 1
        active: {}
        clock: CreateObject("roTimespan")
        fs: CreateObject("roFileSystem")
        nodeEventHandler: invalid
        begin: Http_deviceBegin
        poll: Http_devicePoll
        cancel: Http_deviceCancel
    }
    if config <> invalid then
        if config.caBundle <> invalid then port.caBundle = config.caBundle
        if config.stallSeconds <> invalid then port.stallSeconds = config.stallSeconds
        if config.minBytesPerSecond <> invalid then port.minBytesPerSecond = config.minBytesPerSecond
        if config.msgPort <> invalid then port.msgPort = config.msgPort
    end if
    if port.msgPort = invalid then port.msgPort = CreateObject("roMessagePort")
    return port
end function

function Http_deviceBegin(request as Object) as Integer
    xfer = CreateObject("roUrlTransfer")
    xfer.SetPort(m.msgPort)
    xfer.SetUrl(request.url)
    ' HTTPS with peer and host verification against the firmware CA bundle. HTTP URLs are allowed (many IPTV panels).
    xfer.SetCertificatesFile(m.caBundle)
    xfer.InitClientCertificates()
    xfer.EnablePeerVerification(true)
    xfer.EnableHostVerification(true)
    ' gzip and deflate are negotiated by the firmware when enabled. Whether a given panel honors it is unverified.
    xfer.EnableEncodings(true)
    ' A transfer that moves fewer than minBytesPerSecond for stallSeconds is aborted (stalled connection).
    xfer.SetMinimumTransferRate(m.minBytesPerSecond, m.stallSeconds)
    xfer.RetainBodyOnError(false)
    if request.headers <> invalid then
        for each name in request.headers
            xfer.AddHeader(name, request.headers[name])
        end for
    end if
    id = m.nextId
    m.nextId = id + 1
    timeoutMs = 60000
    if request.timeoutMs <> invalid then timeoutMs = request.timeoutMs
    maxBytes = 0
    if request.maxBytes <> invalid then maxBytes = request.maxBytes
    file = ""
    if request.toFile <> invalid then file = request.toFile
    entry = { id: id, xfer: xfer, host: Http_redact(request.url), startMs: m.clock.TotalMilliseconds(), timeoutMs: timeoutMs, maxBytes: maxBytes, file: file }
    m.active[Str(xfer.GetIdentity()).Trim()] = entry
    if file <> "" then
        m.fs.Delete(file)
        xfer.AsyncGetToFile(file)
    else
        xfer.AsyncGetToString()
    end if
    return id
end function

' One finished transfer, or invalid when none finished within waitMs. Also enforces the overall timeout and the
' size cap of file downloads (checked on every tick, so a runaway body is stopped, not just rejected afterwards).
function Http_devicePoll(waitMs as Integer) as Dynamic
    msg = wait(waitMs, m.msgPort)
    if msg <> invalid then
        t = Type(msg)
        if t = "roUrlEvent" then
            key = Str(msg.GetSourceIdentity()).Trim()
            entry = m.active[key]
            if entry <> invalid then
                m.active.Delete(key)
                return { id: entry.id, result: Http_deviceFinish(m, entry, msg) }
            end if
        else if t = "roSGNodeEvent" then
            if m.nodeEventHandler <> invalid then m.nodeEventHandler(msg)
        end if
    end if
    now = m.clock.TotalMilliseconds()
    for each key in m.active
        entry = m.active[key]
        failure = invalid
        if now - entry.startMs > entry.timeoutMs then
            failure = "timeout"
        else if entry.file <> "" and entry.maxBytes > 0 then
            st = m.fs.Stat(entry.file)
            if st <> invalid then
                if st.size <> invalid then
                    if st.size > entry.maxBytes then failure = "tooLarge"
                end if
            end if
        end if
        if failure <> invalid then
            entry.xfer.AsyncCancel()
            m.active.Delete(key)
            if entry.file <> "" then m.fs.Delete(entry.file)
            return { id: entry.id, result: Http_failure(failure, 0, entry.host) }
        end if
    end for
    return invalid
end function

function Http_deviceFinish(port as Object, entry as Object, ev as Object) as Object
    status = ev.GetResponseCode()
    if entry.file <> "" then
        size = 0
        st = port.fs.Stat(entry.file)
        if st <> invalid then
            if st.size <> invalid then size = st.size
        end if
        res = Http_result(status, size, "", entry.file, entry.host)
        if not res.ok then
            port.fs.Delete(entry.file)
            res.file = ""
        else if entry.maxBytes > 0 and size > entry.maxBytes then
            port.fs.Delete(entry.file)
            res = Http_failure("tooLarge", status, entry.host)
        end if
        return res
    end if
    body = ev.GetString()
    if body = invalid then body = ""
    if entry.maxBytes > 0 and Len(body) > entry.maxBytes then return Http_failure("tooLarge", status, entry.host)
    return Http_result(status, Len(body), body, "", entry.host)
end function

sub Http_deviceCancel(id as Integer)
    for each key in m.active
        entry = m.active[key]
        if entry.id = id then
            entry.xfer.AsyncCancel()
            m.active.Delete(key)
            if entry.file <> "" then m.fs.Delete(entry.file)
            return
        end if
    end for
end sub
