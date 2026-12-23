' Diagnostics that run in a Task. Each job fills a report and sets m.top.result = {id, status, text}.
' Privacy: URLs typed by the owner are never printed or stored; only the host name appears in reports.

sub init()
    m.top.functionName = "runJob"
end sub

sub runJob()
    rep = { lines: [], pass: 0, fail: 0 }
    job = m.top.job
    args = m.top.args
    try
        if job = "registry" then
            checkRegistry(rep)
        else if job = "hash" then
            checkHash(rep)
        else if job = "tls" then
            checkTls(rep, args.tlsUrl)
        else if job = "download" then
            checkDownload(rep, args.textUrl)
        else if job = "device" then
            checkDevice(rep)
        else
            addLine(rep, "FAIL", "Unknown job " + job)
        end if
    catch e
        addLine(rep, "FAIL", "Exception: " + safeStr(e.message))
    end try

    status = "INFO"
    if rep.pass > 0 then status = "PASS"
    if rep.fail > 0 then status = "FAIL"
    text = ""
    for each l in rep.lines
        text = text + l + chr(10)
        print "[spike] " + job + " " + l
    end for
    print "[spike] " + job + " => " + status
    m.top.result = { id: job, status: status, text: text }
end sub

sub addLine(rep as object, level as string, text as string)
    if level = "PASS" then rep.pass = rep.pass + 1
    if level = "FAIL" then rep.fail = rep.fail + 1
    rep.lines.push(level + "  " + text)
end sub

function safeStr(v as dynamic) as string
    if v = invalid then return "invalid"
    t = type(v)
    if t = "String" or t = "roString" then return v
    if t = "Integer" or t = "roInt" or t = "LongInteger" or t = "Float" or t = "roFloat" or t = "Double" or t = "roDouble" then return Str(v).Trim()
    if t = "Boolean" or t = "roBoolean" then
        if v then return "true"
        return "false"
    end if
    if t = "roAssociativeArray" or t = "roArray" then return FormatJson(v)
    return "<" + t + ">"
end function

function hostOf(url as string) as string
    p = Instr(1, url, "://")
    if p = 0 then return "(invalid URL)"
    rest = Mid(url, p + 3)
    for i = 1 to Len(rest)
        c = Mid(rest, i, 1)
        if c = "/" or c = "?" or c = ":" then return Left(rest, i - 1)
    end for
    return rest
end function

' ---------------------------------------------------------------- registry

function randomChunk(size as integer) as string
    ba = CreateObject("roByteArray")
    ba.SetResize(size, true)
    for i = 0 to size - 1
        ba[i] = 33 + Rnd(94) - 1
    end for
    return ba.ToAsciiString()
end function

function compressibleChunk(index as integer, size as integer) as string
    base = "ANALO channel " + index.ToStr() + " favorite progress record; "
    s = ""
    while Len(s) < size
        s = s + base
    end while
    return Left(s, size)
end function

' Writes 1 KB chunks until a Write or Flush fails or maxChunks is reached.
function probeRegistry(compressible as boolean, maxChunks as integer) as object
    reg = CreateObject("roRegistry")
    reg.Delete("spike_probe")
    reg.Flush()
    sec = CreateObject("roRegistrySection", "spike_probe")
    free0 = reg.GetSpaceAvailable()
    flushedBytes = 0
    pending = 0
    failed = false
    failReason = ""
    for i = 0 to maxChunks - 1
        if compressible then
            chunk = compressibleChunk(i, 1024)
        else
            chunk = randomChunk(1024)
        end if
        if not sec.Write("c" + i.ToStr(), chunk) then
            failed = true : failReason = "Write returned false" : exit for
        end if
        pending = pending + 1024
        if i mod 4 = 3 then
            if not sec.Flush() then
                failed = true : failReason = "Flush returned false" : exit for
            end if
            flushedBytes = flushedBytes + pending
            pending = 0
        end if
    end for
    if not failed and pending > 0 then
        if sec.Flush() then flushedBytes = flushedBytes + pending
    end if
    free1 = reg.GetSpaceAvailable()
    reg.Delete("spike_probe")
    reg.Flush()
    return { flushedBytes: flushedBytes, failed: failed, reason: failReason, free0: free0, free1: free1 }
end function

sub checkRegistry(rep as object)
    reg = CreateObject("roRegistry")
    addLine(rep, "INFO", "GetSpaceAvailable at start: " + safeStr(reg.GetSpaceAvailable()) + " bytes")

    ' '.' in section names
    ok = false
    try
        s = CreateObject("roRegistrySection", "spike.dot")
        w = s.Write("k", "v")
        f = s.Flush()
        r = s.Read("k")
        ok = w and f and r = "v"
        reg.Delete("spike.dot")
        reg.Flush()
    catch e
        addLine(rep, "FAIL", "Section name with '.' threw: " + safeStr(e.message))
    end try
    if ok then
        addLine(rep, "PASS", "'.' works in registry section names (write, flush, read)")
    else
        addLine(rep, "FAIL", "'.' did not round-trip in a section name")
    end if

    ' Flush timing
    sec = CreateObject("roRegistrySection", "spike_time")
    t = CreateObject("roTimespan")
    sec.Write("a", randomChunk(1024))
    t.Mark()
    sec.Flush()
    ms1 = t.TotalMilliseconds()
    for i = 0 to 7
        sec.Write("b" + i.ToStr(), randomChunk(1024))
    end for
    t.Mark()
    sec.Flush()
    ms8 = t.TotalMilliseconds()
    t.Mark()
    sec.Flush()
    msNoop = t.TotalMilliseconds()
    reg.Delete("spike_time")
    reg.Flush()
    addLine(rep, "INFO", "Flush after 1 KB: " + ms1.ToStr() + " ms; after 8 KB: " + ms8.ToStr() + " ms; with nothing pending: " + msNoop.ToStr() + " ms")

    ' Capacity (cap 256 chunks = 256 KB so the test stays bounded)
    a = probeRegistry(false, 256)
    reportProbe(rep, "pseudo-random printable text (barely compressible)", a)
    b = probeRegistry(true, 256)
    reportProbe(rep, "repetitive text (highly compressible)", b)
    if not a.failed and not b.failed then
        addLine(rep, "INFO", "Neither probe failed within 256 KB")
    else if b.flushedBytes > a.flushedBytes then
        addLine(rep, "PASS", "Compression helps: " + b.flushedBytes.ToStr() + " vs " + a.flushedBytes.ToStr() + " bytes before failure")
    else
        addLine(rep, "INFO", "No capacity gain from compressible data")
    end if
    addLine(rep, "INFO", "Probe sections were deleted afterwards")
end sub

sub reportProbe(rep as object, label as string, p as object)
    level = "INFO"
    if p.failed then
        msg = "Failed after " + p.flushedBytes.ToStr() + " flushed bytes (" + p.reason + ")"
    else
        msg = "No failure; " + p.flushedBytes.ToStr() + " bytes flushed (hit the 256 KB cap)"
    end if
    addLine(rep, level, label + ": " + msg + ". Free space " + safeStr(p.free0) + " -> " + safeStr(p.free1))
end sub

' ---------------------------------------------------------------- hashing

function toBytes(s as string) as object
    ba = CreateObject("roByteArray")
    ba.FromAsciiString(s)
    return ba
end function

' PBKDF2-HMAC-SHA256, single 32-byte block, built from roHMAC. Returns lowercase hex.
function pbkdf2Block(hm as object, salt as string, iterations as integer) as string
    msg = toBytes(salt)
    msg.Push(0) : msg.Push(0) : msg.Push(0) : msg.Push(1)
    u = hm.Process(msg)
    acc = CreateObject("roByteArray")
    acc.Append(u)
    n = acc.Count()
    for i = 2 to iterations
        u = hm.Process(u)
        for j = 0 to n - 1
            a = acc[j] : b = u[j]
            acc[j] = (a or b) - (a and b) ' XOR; BrightScript has no xor operator
        end for
    end for
    return LCase(acc.ToHexString())
end function

sub checkHash(rep as object)
    names = ["roHMAC", "roEVPDigest", "roEVPCipher", "roEVPKDF", "roByteArray"]
    for each n in names
        o = CreateObject(n)
        if o <> invalid then
            addLine(rep, "INFO", n + ": available")
        else
            addLine(rep, "INFO", n + ": NOT available")
        end if
    end for

    dig = CreateObject("roEVPDigest")
    if dig <> invalid then
        r = dig.Setup("sha256")
        h = LCase(dig.Process(toBytes("abc")))
        if h = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" then
            addLine(rep, "PASS", "SHA-256('abc') matches the known vector (Setup returned " + safeStr(r) + ")")
        else
            addLine(rep, "FAIL", "SHA-256('abc') mismatch: " + h)
        end if
    end if

    hm = CreateObject("roHMAC")
    if hm = invalid then
        addLine(rep, "FAIL", "roHMAC missing: no PBKDF2 building block")
        return
    end if
    sr = hm.Setup("sha256", toBytes("password"))
    if sr <> 0 then
        addLine(rep, "FAIL", "roHMAC.Setup('sha256') returned " + safeStr(sr))
        return
    end if

    v1 = pbkdf2Block(hm, "salt", 1)
    if v1 = "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b" then
        addLine(rep, "PASS", "PBKDF2-HMAC-SHA256 (c=1, 'password'/'salt') matches the known vector")
    else
        addLine(rep, "FAIL", "PBKDF2 c=1 mismatch: " + v1)
    end if
    v2 = pbkdf2Block(hm, "salt", 2)
    if v2 = "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43" then
        addLine(rep, "INFO", "PBKDF2 c=2 matches the known vector")
    else
        addLine(rep, "INFO", "PBKDF2 c=2 differs from the vector I remember (recheck the vector before concluding anything): " + v2)
    end if

    t = CreateObject("roTimespan")
    last = 0
    for each n in [1, 1000, 10000]
        sr = hm.Setup("sha256", toBytes("password"))
        t.Mark()
        x = pbkdf2Block(hm, "salt", n)
        last = t.TotalMilliseconds()
        addLine(rep, "INFO", n.ToStr() + " chained HMAC-SHA256 iterations (PBKDF2 block, incl. XOR loop): " + last.ToStr() + " ms")
    end for
    addLine(rep, "INFO", "Extrapolated 150,000 iterations (Android's count): about " + (last * 15).ToStr() + " ms. Target in ROKU.md: under about 1000 ms")
end sub

' ---------------------------------------------------------------- network

function httpGet(url as string, timeoutMs as integer) as object
    xfer = CreateObject("roUrlTransfer")
    port = CreateObject("roMessagePort")
    xfer.SetPort(port)
    xfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
    xfer.InitClientCertificates()
    xfer.SetUrl(url)
    t = CreateObject("roTimespan")
    t.Mark()
    if not xfer.AsyncGetToString() then
        return { started: false, code: 0, reason: "AsyncGetToString returned false", body: "", ms: 0, timedOut: false }
    end if
    msg = wait(timeoutMs, port)
    ms = t.TotalMilliseconds()
    if type(msg) <> "roUrlEvent" then
        xfer.AsyncCancel()
        return { started: true, code: 0, reason: "timeout", body: "", ms: ms, timedOut: true }
    end if
    return { started: true, code: msg.GetResponseCode(), reason: msg.GetFailureReason(), body: msg.GetString(), ms: ms, timedOut: false }
end function

sub checkTls(rep as object, url as dynamic)
    if url = invalid or url = "" then
        addLine(rep, "FAIL", "No URL set. Use 'Set HTTPS URL'.")
        return
    end if
    host = hostOf(url)
    if Left(LCase(url), 8) <> "https://" then addLine(rep, "INFO", "URL is not https://; this does not test TLS")
    r = httpGet(url, 30000)
    if not r.started then
        addLine(rep, "FAIL", "Request did not start for host " + host + ": " + r.reason)
    else if r.timedOut then
        addLine(rep, "FAIL", "Timeout after " + r.ms.ToStr() + " ms (host " + host + ")")
    else if r.code > 0 then
        addLine(rep, "PASS", "HTTP " + r.code.ToStr() + " from " + host + " in " + r.ms.ToStr() + " ms, " + Len(r.body).ToStr() + " body chars. A status code means the TLS handshake with common:/certs/ca-bundle.crt worked")
    else
        addLine(rep, "FAIL", "Code " + r.code.ToStr() + " from " + host + " after " + r.ms.ToStr() + " ms: " + r.reason)
    end if
    addLine(rep, "INFO", "Ran inside a Task (threading assumption)")
end sub

function memoryMonitor() as dynamic
    try
        return CreateObject("roAppMemoryMonitor")
    catch e
        return invalid
    end try
end function

function availMem(mon as dynamic) as string
    if mon = invalid then return "n/a"
    try
        return safeStr(mon.GetChannelAvailableMemory())
    catch e
        return "n/a"
    end try
end function

sub checkDownload(rep as object, url as dynamic)
    if url = invalid or url = "" then
        addLine(rep, "FAIL", "No text URL set. Use 'Set text download URL' (for example your own M3U playlist).")
        return
    end if
    mon = memoryMonitor()
    host = hostOf(url)
    if mon <> invalid then
        try
            addLine(rep, "INFO", "Channel memory limit: " + safeStr(mon.GetChannelMemoryLimit()) + " bytes; available before: " + availMem(mon))
        catch e
            addLine(rep, "INFO", "roAppMemoryMonitor present but limit call failed")
        end try
    else
        addLine(rep, "INFO", "roAppMemoryMonitor not available on this firmware")
    end if

    r = httpGet(url, 120000)
    if not r.started or r.timedOut or r.code <= 0 then
        addLine(rep, "FAIL", "Download from " + host + " failed (code " + r.code.ToStr() + ", " + r.reason + ", " + r.ms.ToStr() + " ms)")
        return
    end if
    body = r.body
    addLine(rep, "INFO", "HTTP " + r.code.ToStr() + ", " + Len(body).ToStr() + " chars in " + r.ms.ToStr() + " ms; available after download: " + availMem(mon))

    ' Incremental parse keeping only compact records (the ROKU.md proposal).
    t = CreateObject("roTimespan")
    t.Mark()
    n = Len(body)
    cursor = 1
    lines = 0
    records = []
    minAvail = ""
    while cursor <= n
        nl = Instr(cursor, body, chr(10))
        if nl = 0 then nl = n + 1
        line = Mid(body, cursor, nl - cursor)
        cursor = nl + 1
        if Len(line) > 0 then
            lines = lines + 1
            records.push({ n: Left(line, 32), l: Len(line) })
            if lines mod 2000 = 0 then minAvail = availMem(mon)
        end if
    end while
    parseMs = t.TotalMilliseconds()
    addLine(rep, "INFO", "Parsed " + lines.ToStr() + " non-empty lines into compact records in " + parseMs.ToStr() + " ms; available at last 2000-line sample: " + minAvail + "; after parse: " + availMem(mon))
    body = invalid
    addLine(rep, "INFO", "Available after releasing the raw text: " + availMem(mon))
    if lines >= 13000 then
        addLine(rep, "PASS", "Handled " + lines.ToStr() + " lines (target: 13,000)")
    else
        addLine(rep, "INFO", "Source had only " + lines.ToStr() + " lines, fewer than the 13,000 target")
    end if
end sub

' ---------------------------------------------------------------- device

sub checkDevice(rep as object)
    di = CreateObject("roDeviceInfo")
    try
        addLine(rep, "INFO", "GetModel: " + safeStr(di.GetModel()))
    catch e
        addLine(rep, "INFO", "GetModel: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetModelDisplayName: " + safeStr(di.GetModelDisplayName()))
    catch e
        addLine(rep, "INFO", "GetModelDisplayName: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetModelType: " + safeStr(di.GetModelType()))
    catch e
        addLine(rep, "INFO", "GetModelType: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetOSVersion: " + safeStr(di.GetOSVersion()))
    catch e
        addLine(rep, "INFO", "GetOSVersion: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetDisplayType: " + safeStr(di.GetDisplayType()))
    catch e
        addLine(rep, "INFO", "GetDisplayType: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetDisplayMode: " + safeStr(di.GetDisplayMode()))
    catch e
        addLine(rep, "INFO", "GetDisplayMode: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetDisplaySize: " + safeStr(di.GetDisplaySize()))
    catch e
        addLine(rep, "INFO", "GetDisplaySize: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetUIResolution: " + safeStr(di.GetUIResolution()))
    catch e
        addLine(rep, "INFO", "GetUIResolution: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetVideoMode: " + safeStr(di.GetVideoMode()))
    catch e
        addLine(rep, "INFO", "GetVideoMode: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetConnectionType: " + safeStr(di.GetConnectionType()))
    catch e
        addLine(rep, "INFO", "GetConnectionType: unavailable")
    end try
    try
        addLine(rep, "INFO", "GetLinkStatus: " + safeStr(di.GetLinkStatus()))
    catch e
        addLine(rep, "INFO", "GetLinkStatus: unavailable")
    end try
    for each codec in ["mpeg2", "mpeg4 avc", "hevc", "vp9", "av1"]
        try
            addLine(rep, "INFO", "CanDecodeVideo " + codec + ": " + safeStr(di.CanDecodeVideo({ Codec: codec })))
        catch e
            addLine(rep, "INFO", "CanDecodeVideo " + codec + ": unavailable")
        end try
    end for
    for each codec in ["aac", "ac3", "eac3", "mp3", "dts"]
        try
            addLine(rep, "INFO", "CanDecodeAudio " + codec + ": " + safeStr(di.CanDecodeAudio({ Codec: codec })))
        catch e
            addLine(rep, "INFO", "CanDecodeAudio " + codec + ": unavailable")
        end try
    end for
    mon = memoryMonitor()
    if mon <> invalid then
        try
            addLine(rep, "INFO", "GetChannelMemoryLimit: " + safeStr(mon.GetChannelMemoryLimit()))
        catch e
            addLine(rep, "INFO", "GetChannelMemoryLimit: unavailable")
        end try
        try
            addLine(rep, "INFO", "GetChannelAvailableMemory: " + safeStr(mon.GetChannelAvailableMemory()))
        catch e
            addLine(rep, "INFO", "GetChannelAvailableMemory: unavailable")
        end try
        try
            addLine(rep, "INFO", "GetMemoryLimitPercent: " + safeStr(mon.GetMemoryLimitPercent()))
        catch e
            addLine(rep, "INFO", "GetMemoryLimitPercent: unavailable")
        end try
    else
        addLine(rep, "INFO", "roAppMemoryMonitor not available")
    end if
    reg = CreateObject("roRegistry")
    addLine(rep, "INFO", "Registry GetSpaceAvailable: " + safeStr(reg.GetSpaceAvailable()) + " bytes")
    addLine(rep, "INFO", "Device and user identifiers are intentionally not read.")
end sub
