' ANALO catalog snapshot: a compact text cache of one catalog section on the cache volume (never the Registry, which
' has about 32 KB). One file per section, sep-separated lines, read back in chunks so loading never holds the file
' and the catalog at the same time.
'
' Layout of a file:
'     ANALO-SNAP<TAB>1<TAB><sourceKey><TAB><section><TAB><fetchedAtSec>
'     C<TAB><categoryId><TAB><cid><TAB><name><TAB><loaded 0|1>
'     I<TAB><field>...                      items of the category above, columns per Catalog_itemSchema
'
' The file holds no credentials: sourceKey is a SHA-256 prefix of kind, host and user name, and stream URLs are never
' stored (Xtream live URLs are rebuilt from the id, VOD URLs come from the next section load). A category that was
' never fetched is stored with loaded 0 and no items. Tabs and line breaks inside values become spaces.
' Source of truth for the record shapes: XtreamMapper (docs in that file).

function Snap_path(dir as String, sectionKey as String) as String
    return dir + "analo_catalog_" + sectionKey + ".snap"
end function

' Identity of a source for cache validation. Contains no password and cannot be reversed to the credentials.
function Snap_sourceKey(source as Object) as String
    if source.type = "xtream" then return Providers_fingerprint("xtream|" + LCase(source.server.Trim()) + "|" + source.username.Trim())
    return Providers_fingerprint("m3u|" + LCase(source.url.Trim()))
end function

function Snap_clean(v as Dynamic) as String
    if v = invalid then return ""
    s = ""
    if GetInterface(v, "ifString") <> invalid then
        s = v
    else if GetInterface(v, "ifInt") <> invalid or GetInterface(v, "ifLongInt") <> invalid or GetInterface(v, "ifFloat") <> invalid or GetInterface(v, "ifDouble") <> invalid then
        if v = Int(v) then s = StrI(Int(v)).Trim() else s = Str(v).Trim()
    else
        return ""
    end if
    return s.Replace(Chr(9), " ").Replace(Chr(10), " ").Replace(Chr(13), " ")
end function

' section: { key, fetchedAt, categories: [ { id, cid, name, loaded, items } ] }. Returns Boolean.
function Snap_write(path as String, sourceKey as String, section as Object) as Boolean
    schema = Catalog_itemSchema(section.key)
    sep = Chr(9)
    lines = ["ANALO-SNAP" + sep + "1" + sep + sourceKey + sep + section.key + sep + StrI(section.fetchedAt).Trim()]
    for each c in section.categories
        loaded = "0"
        if c.loaded then loaded = "1"
        lines.Push("C" + sep + Snap_clean(c.id) + sep + Snap_clean(c.cid) + sep + Snap_clean(c.name) + sep + loaded)
        if c.loaded and c.items <> invalid then
            for each item in c.items
                row = "I"
                for each col in schema
                    row = row + sep + Snap_clean(item[col[0]])
                end for
                lines.Push(row)
            end for
        end if
    end for
    lines.Push("")
    return WriteAsciiFile(path, lines.Join(Chr(10)))
end function

' Reads a snapshot. Returns invalid when the file is missing, malformed, of another version, other section or other
' source. Otherwise { fetchedAt, categories: [ { id, cid, name, loaded, items } ] }.
function Snap_read(path as String, sourceKey as String, sectionKey as String, chunkBytes as Integer) as Dynamic
    reader = {
        sourceKey: sourceKey
        sectionKey: sectionKey
        schema: Catalog_itemSchema(sectionKey)
        tail: ""
        header: false
        bad: false
        fetchedAt: 0
        categories: []
        current: invalid
        feed: Snap_feed
        line: Snap_line
    }
    r = Lines_feedFile(path, chunkBytes, reader)
    if not r.ok then return invalid
    if reader.tail <> "" then reader.line(reader.tail)
    if reader.bad or not reader.header then return invalid
    return { fetchedAt: reader.fetchedAt, categories: reader.categories }
end function

sub Snap_feed(chunk as String)
    if m.bad then return
    lines = (m.tail + chunk).Split(Chr(10))
    last = lines.Count() - 1
    m.tail = lines[last]
    for i = 0 to last - 1
        m.line(lines[i])
        if m.bad then return
    end for
end sub

sub Snap_line(raw as String)
    line = raw
    if Right(line, 1) = Chr(13) then line = Left(line, Len(line) - 1)
    if line = "" then return
    f = line.Split(Chr(9))
    kind = f[0]
    if not m.header then
        if kind <> "ANALO-SNAP" or f.Count() < 5 or f[1] <> "1" or f[2] <> m.sourceKey or f[3] <> m.sectionKey then
            m.bad = true
            return
        end if
        m.header = true
        ' Val(text, 10) returns an Integer; plain Val returns a 32-bit Float, which cannot hold an epoch time exactly.
        m.fetchedAt = Val(f[4], 10)
        return
    end if
    if kind = "C" then
        if f.Count() < 5 then
            m.bad = true
            return
        end if
        m.current = { id: f[1], cid: f[2], name: f[3], loaded: (f[4] = "1"), items: [], stale: false, failed: false, error: invalid }
        m.categories.Push(m.current)
    else if kind = "I" then
        if m.current = invalid or f.Count() < m.schema.Count() + 1 then
            m.bad = true
            return
        end if
        item = {}
        for i = 0 to m.schema.Count() - 1
            raw = f[i + 1]
            col = m.schema[i]
            if raw = "" then
                item[col[0]] = invalid
            else if col[1] then
                item[col[0]] = Providers_toIntOrInvalid(raw)
                ' (integer columns hold small values: channel numbers, years, durations in ms)
            else
                item[col[0]] = raw
            end if
        end for
        m.current.items.Push(item)
    else
        m.bad = true
    end if
end sub
