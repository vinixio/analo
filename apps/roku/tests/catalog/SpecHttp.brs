' HTTP contract specs: status mapping, redaction, the synchronous helper, JSON reading. The device port (roUrlTransfer)
' cannot be exercised on the host; see the PR for what is unverified.

sub SpecHttp(t as Object)
    t.begin("http")
    table = [[200, "ok"], [204, "ok"], [301, "unknown"], [400, "badRequest"], [401, "unauthorized"], [403, "forbidden"], [404, "notFound"], [408, "timeout"], [410, "notFound"], [429, "tooManyRequests"], [418, "badRequest"], [500, "server"], [503, "server"], [-28, "timeout"], [-6, "network"], [-7, "network"], [-35, "tls"], [-60, "tls"], [-56, "network"], [0, "unknown"]]
    for each row in table
        t.eq(row[1], Http_classify(row[0]), "status " + S(row[0]) + " maps to " + row[1])
    end for
    for each code in Http_codes()
        key = Http_localeKey(code)
        if code = "ok" then
            t.eq("", key, "ok has no locale key")
        else
            t.ok(Left(key, 6) = "error_", "code " + code + " has an Android-named locale key")
        end if
    end for
    t.eq("error_unauthorized", Http_localeKey("forbidden"), "forbidden shows the credentials message")
    t.eq("error_malformed", Http_localeKey("tooLarge"), "too large shows the unreadable-data message")

    t.eq("https://panel.example.test:8443", Http_redact("https://user:pw@Panel.Example.test:8443/live/u/p/1.m3u8?token=abc#x"), "redaction keeps scheme, host and port only")
    t.eq("http://panel.example.test", Http_redact("http://panel.example.test/player_api.php?username=u&password=p"), "redaction drops path and query")
    t.eq("<invalid>", Http_redact("not a url"), "redaction of garbage")
    t.eq("<invalid>", Http_redact(invalid), "redaction of invalid")

    ' synchronous helper over the fake port
    http = Fake_http(Fake_panel(2, 3))
    req = { url: "http://panel.example.test:8080/player_api.php?username=u&password=p&action=get_live_categories", timeoutMs: 1000, maxBytes: 100000 }
    res = Http_fetchSync(http, req)
    t.ok(res.ok, "fetchSync returns an ok result")
    t.eq("http://panel.example.test:8080", res.host, "result carries the host only")
    t.ok(Instr(1, FormatJson(res), "password") = 0 and Instr(1, res.host, "?") = 0, "result holds no credentials or query")
    json = Http_readJson(res, 0)
    t.ok(json.ok and Type(json.json) = "roArray", "readJson parses the body")

    http.forceStatus["get_live_categories"] = 401
    res = Http_fetchSync(http, req)
    t.eq("unauthorized", res.code, "401 is unauthorized")
    t.eq("error_unauthorized", res.localeKey, "401 locale key")

    counter = { n: 0 }
    GetGlobalAA().cancelCalls = 0
    http2 = { pending: [], nextId: 1, begin: Fake_begin, poll: function(w as Integer) as Dynamic
            return invalid
        end function, cancel: function(id as Integer)
            GetGlobalAA().cancelCalls = GetGlobalAA().cancelCalls + 1
        end function, requests: [], maxPending: 0 }
    res = Http_fetchSync(http2, req, 1, function() as Boolean
        return true
    end function)
    t.eq("cancelled", res.code, "cancellation returns the cancelled code")
    t.eq(1, GetGlobalAA().cancelCalls, "cancellation cancels the transfer on the port")

    t.eq("unauthorized", Http_readJson({ body: "", file: "" }, 0).code, "an empty body is unauthorized (Android)")
    t.eq("malformed", Http_readJson({ body: "<html>", file: "" }, 0).code, "garbage is malformed (Android)")
    fs = CreateObject("roFileSystem")
    WriteAsciiFile("tmp:/analotest_json.tmp", "[1,2,3]")
    r = Http_readJson({ body: "", file: "tmp:/analotest_json.tmp" }, 0)
    t.ok(r.ok and r.json.Count() = 3, "readJson reads a downloaded file")
    t.ok(not fs.Exists("tmp:/analotest_json.tmp"), "readJson deletes the downloaded file")
end sub

' A sink that records every chunk it is fed.
function Files_sink() as Object
    return { chunks: [], feed: function(text as String)
            m.chunks.Push(text)
        end function }
end function

sub SpecFiles(t as Object)
    t.begin("files")
    fs = CreateObject("roFileSystem")
    path = "tmp:/analotest_lines.txt"
    lines = []
    for i = 1 to 500
        lines.Push("line number " + S(i) + " " + String(i mod 37, "x"))
    end for
    text = lines.Join(Chr(10)) + Chr(10)
    WriteAsciiFile(path, text)
    sink = Files_sink()
    r = Lines_feedFile(path, 256, sink)
    t.ok(r.ok, "feedFile reads the whole file")
    t.eq(Len(text), r.bytes, "feedFile reports the size")
    joined = ""
    allAligned = true
    for each c in sink.chunks
        joined = joined + c
        if Right(c, 1) <> Chr(10) then allAligned = false
        if Len(c) > 256 then allAligned = false
    end for
    t.eq(text, joined, "chunks reassemble to the original file")
    t.ok(allAligned, "every chunk ends on a line feed and fits the chunk size")
    t.ok(sink.chunks.Count() > 20, "a 256 byte chunk size produces many chunks")

    ' a line longer than a chunk still makes progress
    WriteAsciiFile(path, String(1000, "a") + Chr(10) + "tail" + Chr(10))
    sink = Files_sink()
    r = Lines_feedFile(path, 100, sink)
    joined = ""
    for each c in sink.chunks
        joined = joined + c
    end for
    t.ok(r.ok and joined = String(1000, "a") + Chr(10) + "tail" + Chr(10), "a line longer than the chunk is still read completely")

    ' a file without a trailing line feed
    WriteAsciiFile(path, "a" + Chr(10) + "b")
    sink = Files_sink()
    Lines_feedFile(path, 100, sink)
    t.eq("a" + Chr(10) + "b", sink.chunks.Join(""), "no trailing line feed")

    ' cancellation between chunks, and a missing file
    WriteAsciiFile(path, text)
    sink = Files_sink()
    r = Lines_feedFile(path, 64, sink, function() as Boolean
        return true
    end function)
    t.ok(not r.ok and sink.chunks.Count() = 0, "shouldStop stops before the first chunk")
    t.ok(not Lines_feedFile("tmp:/analotest_missing.txt", 64, Files_sink()).ok, "a missing file is not ok")
    fs.Delete(path)

    ' snapshot round trip
    section = { key: "live", fetchedAt: 1700000123, categories: [
        { id: "xt:1", cid: "1", name: "News" + Chr(9) + "Tab", loaded: true, items: [{ id: "xt:live:1", number: 5, name: "Harbor" + Chr(10) + "News", epgId: "harbor", logo: "https://img.example.test/h.png" }, { id: "xt:live:2", number: invalid, name: "Two", epgId: invalid, logo: invalid }] },
        { id: "xt:2", cid: "2", name: "Kids", loaded: false, items: [] }
    ] }
    snap = "tmp:/analotest_snap.txt"
    t.ok(Snap_write(snap, "key1", section), "snapshot written")
    back = Snap_read(snap, "key1", "live", 128)
    t.ok(back <> invalid, "snapshot read back")
    if back <> invalid then
        t.eq(1700000123, back.fetchedAt, "snapshot keeps the fetch time")
        t.eq(2, back.categories.Count(), "snapshot keeps both categories")
        t.eq("News Tab", back.categories[0].name, "tabs in names become spaces")
        t.ok(back.categories[0].loaded and not back.categories[1].loaded, "loaded flags round trip")
        it = back.categories[0].items[0]
        t.eq("Harbor News", it.name, "line breaks in names become spaces")
        t.eq(5, it.number, "integer fields round trip")
        t.eq("harbor", it.epgId, "text fields round trip")
        it2 = back.categories[0].items[1]
        t.ok(it2.number = invalid and it2.epgId = invalid and it2.logo = invalid, "missing values stay invalid")
        t.eq(0, back.categories[1].items.Count(), "an unloaded category has no items")
    end if
    t.eq(invalid, Snap_read(snap, "other", "live", 128), "a snapshot of another source is ignored")
    t.eq(invalid, Snap_read(snap, "key1", "movies", 128), "a snapshot of another section is ignored")
    WriteAsciiFile(snap, "garbage" + Chr(10))
    t.eq(invalid, Snap_read(snap, "key1", "live", 128), "a corrupt snapshot is ignored")
    WriteAsciiFile(snap, "ANALO-SNAP" + Chr(9) + "1" + Chr(9) + "key1" + Chr(9) + "live" + Chr(9) + "5" + Chr(10) + "I" + Chr(9) + "orphan" + Chr(10))
    t.eq(invalid, Snap_read(snap, "key1", "live", 128), "an item before its category is corrupt")
    t.eq(invalid, Snap_read("tmp:/analotest_nothing.snap", "key1", "live", 128), "a missing snapshot is ignored")
    fs.Delete(snap)
    sk = Snap_sourceKey(Fake_source())
    t.ok(Len(sk) = 16 and Instr(1, sk, "s3cr3t") = 0, "the source key is a hash without the password")
    other = Fake_source()
    other.username = "someone"
    t.ok(Snap_sourceKey(other) <> sk, "a different user has a different key")
end sub
