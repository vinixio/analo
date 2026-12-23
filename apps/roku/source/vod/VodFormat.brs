' ANALO VOD: pure formatting helpers (no SceneGraph, no registry, no network). Mirror apps/android ui/Format.kt
' (formatClock), DetailHero.kt (detailMeta) and Android's "%1$s / %1$d" string templates.
' Prefix AnaloVod_ because brs-node has no namespaces.

function AnaloVod_str(value as Dynamic) as String
    if value = invalid then return ""
    if Analo_Type_isString(value) then return value
    if Analo_Type_isNumber(value) then return Str(value).Trim()
    return ""
end function

function AnaloVod_pad2(n as Integer) as String
    s = Str(n).Trim()
    if Len(s) < 2 then s = "0" + s
    return s
end function

' "h:mm:ss" from one hour up, otherwise "m:ss". Negative or non-number input is 0, as in Android (coerceAtLeast(0)).
function AnaloVod_formatClock(ms as Dynamic) as String
    total = 0
    if Analo_Type_isNumber(ms) then
        if ms > 0 then total = Int(ms / 1000)
    end if
    h = total \ 3600
    m = (total mod 3600) \ 60
    s = total mod 60
    if h > 0 then return Str(h).Trim() + ":" + AnaloVod_pad2(m) + ":" + AnaloVod_pad2(s)
    return Str(m).Trim() + ":" + AnaloVod_pad2(s)
end function

' Whole minutes (floor), used by "detail_progress_min".
function AnaloVod_minutes(ms as Dynamic) as Integer
    if not Analo_Type_isNumber(ms) then return 0
    if ms <= 0 then return 0
    return Int(ms / 60000)
end function

' Substitutes Android-style positional arguments: "%1$s" and "%1$d" take args[0], and so on.
function AnaloVod_fmt(template as String, args as Object) as String
    out = template
    for i = 0 to args.Count() - 1
        v = AnaloVod_str(args[i])
        n = Str(i + 1).Trim()
        out = out.Replace("%" + n + "$s", v)
        out = out.Replace("%" + n + "$d", v)
    end for
    return out
end function

' Rating on 0..10 with one decimal ("7.5"), like String.format("%.1f").
function AnaloVod_ratingText(rating as Dynamic) as Dynamic
    if not Analo_Type_isNumber(rating) then return invalid
    tenths = Int(rating * 10 + 0.5)
    if tenths < 0 then tenths = 0
    return Str(tenths \ 10).Trim() + "." + Str(tenths mod 10).Trim()
end function

' Four-digit year from a release date ("2019-05-02"), or invalid. Android: releaseDate?.take(4)?.toIntOrNull().
function AnaloVod_yearFromDate(releaseDate as Dynamic) as Dynamic
    if not Analo_Type_isString(releaseDate) then return invalid
    head = Left(releaseDate, 4)
    if Len(head) < 4 then return invalid
    for i = 1 to 4
        c = Asc(Mid(head, i, 1))
        if c < 48 or c > 57 then return invalid
    end for
    return Val(head)
end function

' Subtitle line: year, duration, rating, joined by " · "; invalid when all are missing. The star is U+2605.
function AnaloVod_detailMeta(year as Dynamic, durationMs as Dynamic, rating as Dynamic) as Dynamic
    parts = []
    if Analo_Type_isNumber(year) then parts.Push(Str(year).Trim())
    if Analo_Type_isNumber(durationMs) then parts.Push(AnaloVod_formatClock(durationMs))
    r = AnaloVod_ratingText(rating)
    if r <> invalid then parts.Push(Chr(9733) + " " + r)
    if parts.Count() = 0 then return invalid
    return AnaloVod_join(parts, " " + Chr(183) + " ")
end function

function AnaloVod_join(parts as Object, sep as String) as String
    out = ""
    for i = 0 to parts.Count() - 1
        if i > 0 then out = out + sep
        out = out + parts[i]
    end for
    return out
end function

' Poster label: "Title (Year)" when the year is known (Android MoviesScreen.label).
function AnaloVod_itemLabel(item as Object) as String
    title = AnaloVod_str(item.title)
    if Analo_Type_isNumber(item.year) then return title + " (" + Str(item.year).Trim() + ")"
    return title
end function
