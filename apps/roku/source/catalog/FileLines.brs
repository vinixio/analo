' ANALO: bounded-memory reading of a large text file in line-aligned chunks.
'
' Used for big M3U downloads and for catalog snapshots: the file is read in blocks of `chunkBytes`; each block is cut
' after its last line feed, so a multi-byte UTF-8 character is never split between two chunks, and handed to
' sink.feed(text). The sink (M3uParser, snapshot reader) keeps its own partial-line tail. At most one chunk of the
' file exists as a string at any time.
'
' Not verifiable on the host: how roByteArray.ToAsciiString treats non-ASCII bytes on real firmware (it is assumed to
' pass UTF-8 through, which the Phase 0 spike must confirm).

' Returns { ok as Boolean, bytes as Integer, chunks as Integer }. `shouldStop` (optional function) is checked between
' chunks so a cancelled load stops parsing.
function Lines_feedFile(path as String, chunkBytes as Integer, sink as Object, shouldStop = invalid as Dynamic) as Object
    fs = CreateObject("roFileSystem")
    st = fs.Stat(path)
    if st = invalid then return { ok: false, bytes: 0, chunks: 0 }
    ' brs-node answers a missing file with an empty record; firmware answers invalid. Handle both.
    if st.size = invalid then return { ok: false, bytes: 0, chunks: 0 }
    size = st.size
    offset = 0
    chunks = 0
    buf = CreateObject("roByteArray")
    while offset < size
        if shouldStop <> invalid then
            if shouldStop() then return { ok: false, bytes: offset, chunks: chunks }
        end if
        want = chunkBytes
        if offset + want > size then want = size - offset
        buf.Clear()
        if not buf.ReadFile(path, offset, want) then return { ok: false, bytes: offset, chunks: chunks }
        got = buf.Count()
        if got = 0 then return { ok: false, bytes: offset, chunks: chunks }
        take = got
        if offset + got < size then
            cut = got - 1
            while cut >= 0
                if buf[cut] = 10 then exit while
                cut = cut - 1
            end while
            ' No line feed in a whole chunk (a pathological line): take it all rather than loop forever.
            if cut >= 0 then take = cut + 1
        end if
        if take < got then
            buf.Clear()
            buf.ReadFile(path, offset, take)
        end if
        sink.feed(buf.ToAsciiString())
        offset = offset + take
        chunks = chunks + 1
    end while
    return { ok: true, bytes: size, chunks: chunks }
end function
