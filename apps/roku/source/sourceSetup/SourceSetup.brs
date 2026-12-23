' ANALO Roku source entry (stream S7b): pure helpers for the source form, the no-source screen and Settings.
'
' No SceneGraph, no networking, no registry, and NO PRINT STATEMENTS: the values handled here include Xtream
' passwords and M3U URLs that can carry tokens. tests/run-source.mjs fails the build if a `print` appears in
' this folder or in components/screens/source. Rules follow Android (core/domain SourceConfig.kt: SourceValidator and
' Redaction), the source of truth. Prefix: SourceSetup_.

' Issue codes, in the order Android reports them.
function SourceSetup_issueKey(issue as String) as String
    if issue = "invalidUrl" then return "issue_invalid_url"
    if issue = "missingUsername" then return "issue_missing_username"
    if issue = "missingPassword" then return "issue_missing_password"
    return "error_invalid_config"
end function

' Error codes of the connection-test and save ports, mapped to the Android string keys.
function SourceSetup_errorKey(code as Dynamic) as String
    if code = "network" then return "error_network"
    if code = "unauthorized" then return "error_unauthorized"
    if code = "malformed" then return "error_malformed"
    if code = "empty" then return "error_empty"
    return "error_invalid_config"
end function

function SourceSetup_isString(v as Dynamic) as Boolean
    t = Type(v)
    return t = "String" or t = "roString"
end function

' Trims a string; anything that is not a string becomes "".
function SourceSetup_trim(v as Dynamic) as String
    if not SourceSetup_isString(v) then return ""
    return v.Trim()
end function

' Splits an http(s) URL into { scheme, host, port, hasUserInfo, rest } or returns invalid. The port is a string
' ("" when absent) and must be 1..65535 when present. A host is required.
function SourceSetup_parseUrl(raw as Dynamic) as Dynamic
    s = SourceSetup_trim(raw)
    if s = "" then return invalid
    re = CreateObject("roRegex", "^(https?)://(?:([^/?#@]*)@)?(\[[^\]/?#]+\]|[^/:?#@\s\[\]]+)(?::([0-9]*))?([/?#].*)?$", "i")
    parts = re.Match(s)
    if parts.Count() < 4 then return invalid
    port = ""
    if parts.Count() > 4 then port = parts[4]
    if port <> ""
        n = Val(port)
        if n < 1 or n > 65535 then return invalid
    else if Instr(1, s, "://" + parts[3] + ":") > 0
        ' "http://host:" with an empty port is malformed.
        return invalid
    end if
    rest = ""
    if parts.Count() > 5 then rest = parts[5]
    userInfo = ""
    if parts.Count() > 2 then userInfo = parts[2]
    return { scheme: LCase(parts[1]), host: parts[3], port: port, hasUserInfo: (userInfo <> ""), rest: rest }
end function

function SourceSetup_isHttpUrl(raw as Dynamic) as Boolean
    return SourceSetup_parseUrl(raw) <> invalid
end function

' Xtream server address: trimmed, trailing slashes removed (so "http://h:8080/" and "http://h:8080" are the same).
' The path, if any, is kept (some panels live under a prefix). Nothing is added: a missing scheme stays invalid.
function SourceSetup_normalizeServer(raw as Dynamic) as String
    s = SourceSetup_trim(raw)
    while Len(s) > 0 and Right(s, 1) = "/"
        s = Left(s, Len(s) - 1)
    end while
    return s
end function

' M3U address: trimmed only (the query often holds the account token and must be kept byte for byte).
function SourceSetup_normalizeM3u(raw as Dynamic) as String
    return SourceSetup_trim(raw)
end function

' What the keyboard starts with for an empty address field, so only the host has to be typed.
function SourceSetup_urlSeed(current as Dynamic) as String
    s = SourceSetup_trim(current)
    if s = "" then return "http://"
    return s
end function

' Safe text for the screen and diagnostics: scheme://host[:port]. Never user info, path, query or password.
' Returns "" when the address is not a valid http(s) URL.
function SourceSetup_hostOnly(raw as Dynamic) as String
    p = SourceSetup_parseUrl(raw)
    if p = invalid then return ""
    out = p.scheme + "://" + p.host
    if p.port <> "" then out = out + ":" + p.port
    return out
end function

' A fixed-length mask: never reveals how long the secret is. "" stays "".
function SourceSetup_mask(v as Dynamic) as String
    if not SourceSetup_isString(v) then return ""
    if Len(v) = 0 then return ""
    return String(8, Chr(8226))
end function

' Form draft -> normalized config in the shape the source store takes (source/store SourceStore.brs):
'   {type:"xtream", server, username, password} or {type:"m3u", url}.
' The password is kept exactly as typed (it may legitimately start or end with a space); other fields are trimmed.
function SourceSetup_toConfig(draft as Object) as Object
    if draft.type = "m3u"
        return { type: "m3u", url: SourceSetup_normalizeM3u(draft.url) }
    end if
    pw = ""
    if SourceSetup_isString(draft.password) then pw = draft.password
    return { type: "xtream", server: SourceSetup_normalizeServer(draft.server), username: SourceSetup_trim(draft.username), password: pw }
end function

' Returns the issue codes for a normalized config, [] when it is valid. Same rules as Android SourceValidator.
function SourceSetup_validate(config as Object) as Object
    issues = []
    if config.type = "m3u"
        if not SourceSetup_isHttpUrl(config.url) then issues.Push("invalidUrl")
    else if config.type = "xtream"
        if not SourceSetup_isHttpUrl(config.server) then issues.Push("invalidUrl")
        if SourceSetup_trim(config.username) = "" then issues.Push("missingUsername")
        if SourceSetup_trim(config.password) = "" then issues.Push("missingPassword")
    else
        issues.Push("invalidUrl")
    end if
    return issues
end function

' Replaces %1$s, %2$s, ... in an Android-style template. Only %N$s is supported.
function SourceSetup_format(template as String, args as Object) as String
    out = template
    for i = 0 to args.Count() - 1
        out = out.Replace("%" + (i + 1).ToStr() + "$s", args[i])
    end for
    return out
end function

' Type code ("xtream" or "m3u") -> Android string key.
function SourceSetup_typeKey(kind as Dynamic) as String
    if kind = "m3u" then return "source_type_m3u"
    return "source_type_xtream"
end function

' The row model of the form for a type: ordered ids. Used by the screen and by the tests.
function SourceSetup_rows(kind as Dynamic) as Object
    if kind = "m3u" then return ["type", "url", "test", "save", "back"]
    return ["type", "server", "username", "password", "test", "save", "back"]
end function

' Which settings fields hold a secret and must be masked while shown.
function SourceSetup_isSecretField(id as Dynamic) as Boolean
    return id = "password" or id = "username" or id = "url"
end function

' Language codes offered by Settings.
function SourceSetup_languages() as Object
    return ["en", "es"]
end function

function SourceSetup_isLanguage(code as Dynamic) as Boolean
    return code = "en" or code = "es"
end function

' Maps a locale such as "es_MX" to "es" or "en", the same rule as AnaloLocale_pick.
function SourceSetup_languageOf(locale as Dynamic) as String
    if SourceSetup_isString(locale) and Left(LCase(locale), 2) = "es" then return "es"
    return "en"
end function
