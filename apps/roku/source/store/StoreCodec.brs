' ANALO Roku store: text codec helpers (stream S3).
' Pure functions, no I/O. Every public name is prefixed AnaloStore_ because all BrightScript files in source/
' share one global namespace.

' Escapes the characters the store uses as separators. Reversible with AnaloStore_unescape.
function AnaloStore_escape(s as String) as String
    out = s.Replace("%", "%25")
    out = out.Replace(",", "%2C")
    out = out.Replace(";", "%3B")
    out = out.Replace("|", "%7C")
    out = out.Replace(Chr(10), "%0A")
    return out
end function

function AnaloStore_unescape(s as String) as String
    if Instr(1, s, "%") = 0 then return s
    out = s.Replace("%2C", ",")
    out = out.Replace("%3B", ";")
    out = out.Replace("%7C", "|")
    out = out.Replace("%0A", Chr(10))
    out = out.Replace("%25", "%")
    return out
end function

' Splits on a literal separator and keeps empty fields. An empty input gives an empty array.
function AnaloStore_split(s as String, sep as String) as Object
    out = []
    if s = "" then return out
    start = 1
    seplen = Len(sep)
    while true
        p = Instr(start, s, sep)
        if p = 0
            out.Push(Mid(s, start))
            exit while
        end if
        out.Push(Mid(s, start, p - start))
        start = p + seplen
    end while
    return out
end function

function AnaloStore_join(items as Object, sep as String) as String
    out = ""
    first = true
    for each item in items
        if first
            out = item
            first = false
        else
            out = out + sep + item
        end if
    end for
    return out
end function

' Approximate UTF-8 size of a string. Pure ASCII (the common case) is just Len().
function AnaloStore_byteLength(s as String) as Integer
    n = Len(s)
    re = CreateObject("roRegex", "[^\x00-\x7f]", "")
    if not re.IsMatch(s) then return n
    total = 0
    for i = 1 to n
        c = Asc(Mid(s, i, 1))
        if c < 128
            total = total + 1
        else if c < 2048
            total = total + 2
        else if c < 65536
            total = total + 3
        else
            total = total + 4
        end if
    end for
    return total
end function

' Content ids are compacted by replacing the known provider prefixes with one letter. Reversible.
function AnaloStore_idPrefixes() as Object
    return [
        ["xt:live:", "l"],
        ["xt:vod:", "v"],
        ["xt:series:", "s"],
        ["xt:episode:", "e"],
        ["m3u:", "m"]
    ]
end function

function AnaloStore_packId(id as String) as String
    for each p in AnaloStore_idPrefixes()
        n = Len(p[0])
        if Left(id, n) = p[0] then return p[1] + AnaloStore_escape(Mid(id, n + 1))
    end for
    return "~" + AnaloStore_escape(id)
end function

function AnaloStore_unpackId(packed as String) as String
    if packed = "" then return ""
    tag = Left(packed, 1)
    body = AnaloStore_unescape(Mid(packed, 2))
    if tag = "~" then return body
    for each p in AnaloStore_idPrefixes()
        if p[1] = tag then return p[0] + body
    end for
    return ""
end function

' Packs an array of content ids into one comma-separated string.
function AnaloStore_packIdList(ids as Object) as String
    parts = []
    for each id in ids
        parts.Push(AnaloStore_packId(id))
    end for
    return AnaloStore_join(parts, ",")
end function

function AnaloStore_unpackIdList(s as String) as Object
    out = []
    for each part in AnaloStore_split(s, ",")
        id = AnaloStore_unpackId(part)
        if id <> "" then out.Push(id)
    end for
    return out
end function

' Parses a non-negative decimal string of up to 15 digits. Returns Integer when it fits in 9 digits,
' LongInteger otherwise, invalid when malformed. (Val() would lose precision on 13-digit timestamps.)
function AnaloStore_parseNum(s as String) as Dynamic
    re = CreateObject("roRegex", "^[0-9]{1,15}$", "")
    if not re.IsMatch(s) then return invalid
    n = Len(s)
    if n <= 9 then return s.ToInt()
    hi = Left(s, n - 9).ToInt()
    lo = Right(s, 9).ToInt()
    return (hi * 1000000000&) + lo
end function

' Converts any BrightScript number to a non-negative LongInteger. Returns invalid for non-numbers or negatives.
function AnaloStore_toLong(n as Dynamic) as Dynamic
    t = Type(n)
    if t = "Integer" or t = "roInt" or t = "roInteger"
        if n < 0 then return invalid
        return n * 1&
    else if t = "LongInteger" or t = "roLongInteger"
        if n < 0 then return invalid
        return n
    else if t = "Float" or t = "Double" or t = "roFloat" or t = "roDouble"
        if n < 0 then return invalid
        hi = Fix(n / 1000000000#)
        lo = Fix(n - hi * 1000000000#)
        return (hi * 1000000000&) + lo
    end if
    return invalid
end function

function AnaloStore_numStr(n as Dynamic) as String
    v = AnaloStore_toLong(n)
    if v = invalid then return ""
    return v.ToStr().Trim()
end function

' Profile and content ids used in section names must be simple.
function AnaloStore_validProfileId(id as Dynamic) as Boolean
    if Type(id) <> "String" and Type(id) <> "roString" then return false
    re = CreateObject("roRegex", "^[A-Za-z0-9_-]{1,64}$", "")
    return re.IsMatch(id)
end function

function AnaloStore_validContentId(id as Dynamic) as Boolean
    if Type(id) <> "String" and Type(id) <> "roString" then return false
    n = Len(id)
    return n > 0 and n <= 512
end function

function AnaloStore_isString(v as Dynamic) as Boolean
    t = Type(v)
    return t = "String" or t = "roString"
end function
