' Localization loader. Roku's native tr() resolves by the English source text and depends on the firmware; this
' loader keeps Android-style string keys (splash_tagline, nav_live_tv, ...) and reads the same Roku
' locale/<locale>/translations.ts files, so the files stay valid for Roku tooling.
' Format assumption (not verified on a device): <TS><context><message><source>key</source><translation>text
' </translation></message></context></TS>, one element per line.

' Maps a device locale (for example "es_MX") to a shipped one. Anything not Spanish falls back to English.
function AnaloLocale_pick(deviceLocale as Dynamic) as String
    if deviceLocale <> invalid and Left(LCase(deviceLocale), 2) = "es" then return "es_ES"
    return "en_US"
end function

' Parses translations.ts text into { key: text }.
function AnaloLocale_parse(text as String) as Object
    table = {}
    key = invalid
    for each line in text.Split(Chr(10))
        s = line.Trim()
        if Left(s, 8) = "<source>"
            key = AnaloLocale_between(s, "<source>", "</source>")
        else if Left(s, 13) = "<translation>" and key <> invalid
            table[key] = AnaloLocale_unescape(AnaloLocale_between(s, "<translation>", "</translation>"))
            key = invalid
        end if
    end for
    return table
end function

function AnaloLocale_between(s as String, open as String, close as String) as String
    startAt = Len(open)
    endAt = Instr(1, s, close)
    if endAt = 0 then return Mid(s, startAt + 1)
    return Mid(s, startAt + 1, endAt - startAt - 1)
end function

function AnaloLocale_unescape(s as String) as String
    s = s.Replace("&lt;", "<")
    s = s.Replace("&gt;", ">")
    s = s.Replace("&quot;", Chr(34))
    s = s.Replace("&apos;", "'")
    return s.Replace("&amp;", "&")
end function

' Loads the table for a locale from the package. English is the base: Spanish keys override it.
function AnaloLocale_load(locale as String) as Object
    table = AnaloLocale_readFile("pkg:/locale/en_US/translations.ts")
    if locale <> "en_US"
        for each pair in AnaloLocale_readFile("pkg:/locale/" + locale + "/translations.ts").Items()
            table[pair.key] = pair.value
        end for
    end if
    return table
end function

function AnaloLocale_readFile(path as String) as Object
    text = ReadAsciiFile(path)
    if text = invalid or text = "" then return {}
    return AnaloLocale_parse(text)
end function

' Looks a key up; a missing key returns the key itself so a gap is visible rather than blank.
function AnaloLocale_tr(table as Object, key as String) as String
    if table <> invalid and table.DoesExist(key) then return table[key]
    return key
end function
