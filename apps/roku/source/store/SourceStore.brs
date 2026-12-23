' ANALO Roku store: IPTV source settings (stream S3).
'
' SENSITIVE. Lives in its own Registry section (a_s), never in a profile or sync section, never exported to
' sync, never logged. Nothing in this file prints. The Registry is not documented as encrypted (ROKU.md section 6
' and 8), so this is "separate and minimal", not "protected".
'
' Keys in a_s: t = "x" (Xtream Codes) or "m" (M3U); x: h (server), u (username), w (password); m: l (url).

function AnaloStore_isHttpUrl(v as Dynamic) as Boolean
    if Type(v) <> "String" and Type(v) <> "roString" then return false
    return CreateObject("roRegex", "^https?://[^/?#\s]+", "i").IsMatch(v.Trim())
end function

' Returns {type:"xtream", server, username, password} or {type:"m3u", url}, or invalid when none is stored.
function AnaloStore_sourceGet() as Dynamic
    ctx = m.ctx
    sec = AnaloStore_sourceSection()
    t = AnaloStore_readString(ctx, sec, "t")
    if t = "x"
        return {
            type: "xtream",
            server: AnaloStore_readString(ctx, sec, "h"),
            username: AnaloStore_readString(ctx, sec, "u"),
            password: AnaloStore_readString(ctx, sec, "w")
        }
    else if t = "m"
        return { type: "m3u", url: AnaloStore_readString(ctx, sec, "l") }
    end if
    return invalid
end function

' config is {type:"xtream", server, username, password} or {type:"m3u", url}. Replaces any stored source.
' If the write does not fit or fails, NO source is left stored (never a half-written credential set).
function AnaloStore_sourceSet(config as Object) as Object
    ctx = m.ctx
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    sec = AnaloStore_sourceSection()
    pairs = []
    if config.type = "xtream"
        if not AnaloStore_isHttpUrl(config.server) then return AnaloStore_fail("invalid")
        if not AnaloStore_isString(config.username) or not AnaloStore_isString(config.password) then return AnaloStore_fail("invalid")
        if config.username.Trim() = "" or config.password = "" then return AnaloStore_fail("invalid")
        pairs = [["t", "x"], ["h", config.server.Trim()], ["u", config.username.Trim()], ["w", config.password]]
    else if config.type = "m3u"
        if not AnaloStore_isHttpUrl(config.url) then return AnaloStore_fail("invalid")
        pairs = [["t", "m"], ["l", config.url.Trim()]]
    else
        return AnaloStore_fail("invalid")
    end if
    AnaloStore_dropSection(ctx, sec)
    for each p in pairs
        r = AnaloStore_set(ctx, sec, p[0], p[1])
        if not r.ok
            AnaloStore_dropSection(ctx, sec)
            AnaloStore_commit(ctx)
            return r
        end if
    end for
    return AnaloStore_commit(ctx)
end function

function AnaloStore_sourceClear() as Object
    ctx = m.ctx
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    AnaloStore_dropSection(ctx, AnaloStore_sourceSection())
    return AnaloStore_commit(ctx)
end function

' Safe text for diagnostics and UI: kind plus scheme://host[:port] only. Never user info, path, query or password.
function AnaloStore_sourceDescribe() as String
    cfg = m.get()
    if cfg = invalid then return "none"
    url = ""
    kind = cfg.type
    if kind = "xtream" then url = cfg.server else url = cfg.url
    re = CreateObject("roRegex", "^(https?)://(?:[^/?#@]*@)?([^/:?#]+)(:[0-9]+)?", "i")
    parts = re.Match(url.Trim())
    if parts.Count() < 3 then return kind + " <invalid>"
    port = ""
    if parts.Count() > 3 then port = parts[3]
    return kind + " " + LCase(parts[1]) + "://" + parts[2] + port
end function
