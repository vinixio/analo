' ANALO app: source entry plumbing. Pure BrightScript. The URLs built here carry credentials: they exist only inside the
' request object handed to HttpTask and are never logged, printed or stored.

' The HTTP request that checks a draft source. Xtream: the panel's auth call; M3U: the playlist itself, capped.
function AppSource_probeRequest(config as object) as dynamic
    if config.type = "xtream" then
        base = config.server.Trim()
        while Right(base, 1) = "/"
            base = Left(base, Len(base) - 1)
        end while
        return { url: base + "/player_api.php?username=" + Providers_pathEncode(config.username) + "&password=" + Providers_pathEncode(config.password), timeoutMs: 20000, maxBytes: 1048576 }
    end if
    if config.type = "m3u" then return { url: config.url.Trim(), timeoutMs: 30000, maxBytes: 4194304 }
    return invalid
end function

' Maps an HttpCore result for a probe to { ok, error } using the SourceForm error codes
' (network | unauthorized | malformed | empty | invalid).
function AppSource_interpretProbe(config as object, result as object) as object
    if not result.ok then return { ok: false, error: AppSource_formError(result.code) }
    body = result.body
    if body = invalid then body = ""
    if config.type = "m3u" then
        if Left(body.Trim(), 7) <> "#EXTM3U" then return { ok: false, error: "malformed" }
        return { ok: true }
    end if
    json = ParseJson(body)
    if json = invalid or Type(json) <> "roAssociativeArray" then return { ok: false, error: "malformed" }
    info = json.user_info
    if Type(info) <> "roAssociativeArray" then return { ok: false, error: "unauthorized" }
    auth = info.auth
    if auth = invalid then return { ok: true }
    txt = Providers_jsonText(auth)
    if txt = invalid then return { ok: true }
    txt = LCase(txt)
    if txt = "0" or txt = "false" then return { ok: false, error: "unauthorized" }
    return { ok: true }
end function

' Http_codes value -> SourceForm error code.
function AppSource_formError(code as string) as string
    if code = "unauthorized" or code = "forbidden" then return "unauthorized"
    if code = "malformed" or code = "tooLarge" then return "malformed"
    if code = "empty" then return "empty"
    if code = "invalidConfig" then return "invalid"
    return "network"
end function

' Safe summary for SettingsScreen.current: { type, host } or invalid. Never a secret.
function AppSource_describe(config as dynamic) as dynamic
    if not Analo_Type_isMap(config) then return invalid
    raw = ""
    if config.type = "xtream" then raw = config.server else raw = config.url
    return { type: config.type, host: SourceSetup_hostOnly(raw) }
end function
