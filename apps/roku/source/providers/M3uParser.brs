' ANALO providers: tolerant, incremental M3U/M3U8 parser. Every string in the playlist is untrusted input.
' Mirrors core/providers M3uParser.kt: same tolerance, same stable ids, same 100,000 channel cap.
'
' Usage (typically inside a Task, one chunk per received block of the HTTP body):
'     parser = M3uParser_create(options)
'     parser.feed(chunk)           ' any number of times, chunk boundaries may fall inside a line
'     catalog = parser.finish()    ' { categories, locators, channelCount, truncated }
'
' options (all optional):
'     isCategoryVisible: function(categoryId as String, categoryName as String) as Boolean
'         Ingest filter. It is called once per distinct group, as a method of the options object (so `m` is the
'         options object). Channels of a group that returns false are dropped before they are stored. Their ids
'         are still reserved and they still count towards the cap, so ids and the cap never depend on which
'         categories the household hides.
'
' catalog.categories: array of { id, name, channels } in first-seen group order.
' catalog.channels:   array of { id, number, name, epgId, logo } (number/epgId/logo are invalid when absent).
' catalog.locators:   associative array content id -> stream URL. Secret-bearing: never log it, never put it in
'                     UI state, resolve it only after an authorization check.
' Memory: the playlist is never held whole. Only the current partial line, compact channel records and the
' locator map are kept.

function M3uParser_create(options = invalid as Dynamic) as Object
    parser = {
        options: options
        maxChannels: 100000
        tail: ""
        pending: invalid
        count: 0
        truncated: false
        groups: {}
        groupOrder: []
        usedIds: {}
        locators: {}
        attrRegex: CreateObject("roRegex", "([A-Za-z0-9_-]+)=""([^""]*)""", "")
        feed: M3uParser_feed
        finish: M3uParser_finish
        processLine: M3uParser_processLine
        parseExtinf: M3uParser_parseExtinf
        uniqueId: M3uParser_uniqueId
        groupFor: M3uParser_groupFor
    }
    parser.groups.SetModeCaseSensitive()
    parser.usedIds.SetModeCaseSensitive()
    parser.locators.SetModeCaseSensitive()
    return parser
end function

' Convenience for small inputs and tests: parse a whole playlist held in memory.
function M3uParser_parse(text as String, options = invalid as Dynamic) as Object
    parser = M3uParser_create(options)
    parser.feed(text)
    return parser.finish()
end function

sub M3uParser_feed(chunk as String)
    ' CR becomes LF so CRLF and lone CR both split lines (an extra empty line is ignored).
    text = (m.tail + chunk).Replace(Chr(13), Chr(10))
    lines = text.Split(Chr(10))
    last = lines.Count() - 1
    m.tail = lines[last]
    for i = 0 to last - 1
        m.processLine(lines[i])
    end for
end sub

function M3uParser_finish() as Object
    if m.tail <> "" then
        m.processLine(m.tail)
        m.tail = ""
    end if
    categories = []
    channels = []
    for each key in m.groupOrder
        group = m.groups[key]
        if group.visible then
            categories.Push({ id: group.id, name: group.name, channels: group.channels })
            for each channel in group.channels
                channels.Push(channel)
            end for
        end if
    end for
    return {
        categories: categories
        channels: channels
        locators: m.locators
        channelCount: m.count
        truncated: m.truncated
    }
end function

sub M3uParser_processLine(raw as String)
    line = raw.Trim()
    if UCase(Left(line, 7)) = "#EXTINF" then
        m.pending = m.parseExtinf(line)
    else if Left(line, 1) = "#" or line = "" then
        ' comment or blank: keeps a pending EXTINF, like Android
    else if m.pending <> invalid and Providers_isHttpUrl(line) and m.count < m.maxChannels then
        info = m.pending
        m.pending = invalid
        id = m.uniqueId(info)
        m.count = m.count + 1
        group = m.groupFor(info.group)
        if group.visible then
            name = info.name
            if name.Trim() = "" then name = id
            group.channels.Push({ id: id, number: info.number, name: name, epgId: info.tvgId, logo: info.logo })
            m.locators[id] = line
        end if
    else
        if m.pending <> invalid and m.count >= m.maxChannels then m.truncated = true
        m.pending = invalid
    end if
end sub

function M3uParser_parseExtinf(line as String) as Object
    attrs = {}
    if Instr(1, line, "=""") > 0 then
        for each found in m.attrRegex.MatchAll(line)
            attrs[LCase(found[1])] = found[2]
        end for
    end if
    ' Name: text after the last comma ("" when there is none), then tvg-name.
    name = ""
    parts = line.Split(",")
    if parts.Count() > 1 then name = parts[parts.Count() - 1].Trim()
    if name.Trim() = "" then
        name = ""
        if attrs["tvg-name"] <> invalid then name = attrs["tvg-name"]
    end if
    group = "Uncategorized"
    if attrs["group-title"] <> invalid and attrs["group-title"].Trim() <> "" then group = attrs["group-title"].Trim()
    tvgId = invalid
    if attrs["tvg-id"] <> invalid and attrs["tvg-id"].Trim() <> "" then tvgId = attrs["tvg-id"].Trim()
    number = invalid
    if attrs["tvg-chno"] <> invalid then number = Providers_toIntOrInvalid(attrs["tvg-chno"].Trim())
    return { name: name, group: group, tvgId: tvgId, number: number, logo: Providers_httpOrInvalid(attrs["tvg-logo"]) }
end function

' Stable identity: provider tvg-id when present, otherwise a fingerprint of name + group. Never derived from the
' stream URL. Duplicates get a deterministic "#n" ordinal suffix starting at 2.
function M3uParser_uniqueId(info as Object) as String
    source = info.name + "|" + info.group
    if info.tvgId <> invalid then source = info.tvgId
    base = "m3u:" + Providers_fingerprint(source)
    candidate = base
    n = 2
    while m.usedIds.DoesExist(candidate)
        candidate = base + "#" + Str(n).Trim()
        n = n + 1
    end while
    m.usedIds[candidate] = true
    return candidate
end function

' Group bookkeeping. Groups are case-sensitive (like the Kotlin map) although two names that differ only in case
' share one category id, exactly as on Android.
function M3uParser_groupFor(name as String) as Object
    group = m.groups[name]
    if group = invalid then
        id = "m3u:" + Providers_fingerprint(name)
        visible = true
        if m.options <> invalid then
            if m.options.isCategoryVisible <> invalid then visible = m.options.isCategoryVisible(id, name)
        end if
        group = { id: id, name: name, visible: visible, channels: [] }
        m.groups[name] = group
        m.groupOrder.Push(name)
    end if
    return group
end function
