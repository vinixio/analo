' ANALO providers: shared helpers for the M3U parser and the Xtream mapper.
' Source of truth: core/providers (M3uParser.kt, XtreamClient.kt). Keep behavior identical to Android.

' First 8 bytes (16 lowercase hex chars) of SHA-256 over the lower-cased UTF-8 value. Matches M3uParser.fingerprint.
' roEVPDigest and roByteArray are documented BrightScript components. The digest object is cached in the global AA,
' so a 13,000 channel import does not create 26,000 components.
function Providers_fingerprint(value as String) as String
    ga = GetGlobalAA()
    if ga.analoDigest = invalid then
        ga.analoDigest = CreateObject("roEVPDigest")
        ga.analoBytes = CreateObject("roByteArray")
    end if
    ga.analoDigest.Setup("sha256")
    ga.analoBytes.FromAsciiString(LCase(value))
    return Left(LCase(ga.analoDigest.Process(ga.analoBytes)), 16)
end function

' Kotlin startsWith("http://" | "https://", ignoreCase = true), used for stream locators.
function Providers_isHttpUrl(url as String) as Boolean
    head = LCase(Left(url, 8))
    return Left(head, 7) = "http://" or head = "https://"
end function

' Case-sensitive http(s) check, used for logos and artwork (Android keeps only these, anything else becomes null).
function Providers_httpOrInvalid(raw as Dynamic) as Dynamic
    if raw = invalid then return invalid
    s = raw.Trim()
    if Left(s, 7) = "http://" or Left(s, 8) = "https://" then return s
    return invalid
end function

' Kotlin String.toIntOrNull(): optional sign, digits only, must fit in 32 bits. Returns invalid otherwise.
function Providers_toIntOrInvalid(s as Dynamic) as Dynamic
    if s = invalid then return invalid
    if GetInterface(s, "ifString") = invalid then return invalid
    if s = "" then return invalid
    digits = s
    negative = false
    first = Left(s, 1)
    if first = "-" or first = "+" then
        negative = (first = "-")
        digits = Mid(s, 2)
    end if
    n = Len(digits)
    if n = 0 or n > 10 then return invalid
    for i = 1 to n
        c = Asc(Mid(digits, i, 1))
        if c < 48 or c > 57 then return invalid
    end for
    if n = 10 then
        limit = "2147483647"
        if negative then limit = "2147483648"
        if digits > limit then return invalid
        if negative and digits = limit then return -2147483647 - 1
    end if
    value = Val(digits)
    if negative then return -value
    return value
end function

' JsonPrimitive.contentOrNull: numbers and booleans become their text, strings stay as they are, null and
' nested objects/arrays become invalid.
function Providers_jsonText(v as Dynamic) as Dynamic
    if v = invalid then return invalid
    t = Type(v)
    if t = "String" or t = "roString" then return v
    if t = "Integer" or t = "roInt" or t = "LongInteger" or t = "roLongInteger" then return Str(v).Trim()
    if t = "Float" or t = "roFloat" or t = "Double" or t = "roDouble" then
        if v = Int(v) then return Str(Int(v)).Trim()
        return Str(v).Trim()
    end if
    if t = "Boolean" or t = "roBoolean" then
        if v then return "true"
        return "false"
    end if
    return invalid
end function

' Java URLEncoder.encode(v, "UTF-8") with "+" replaced by "%20" (XtreamClient.pathEnc).
function Providers_pathEncode(value as String) as String
    bytes = CreateObject("roByteArray")
    bytes.FromAsciiString(value)
    out = ""
    for i = 0 to bytes.Count() - 1
        b = bytes[i]
        isSafe = (b >= 48 and b <= 57) or (b >= 65 and b <= 90) or (b >= 97 and b <= 122) or b = 46 or b = 45 or b = 42 or b = 95
        if isSafe then
            out = out + Chr(b)
        else
            hex = UCase(StrI(b, 16))
            if Len(hex) < 2 then hex = "0" + hex
            out = out + "%" + hex
        end if
    end for
    return out
end function
