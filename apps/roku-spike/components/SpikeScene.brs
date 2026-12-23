' Spike menu. Owner-typed URLs live only in m.values (memory): never persisted, never printed.

sub init()
    m.menu = m.top.findNode("menu")
    m.playMenu = m.top.findNode("playMenu")
    m.detail = m.top.findNode("detail")
    m.hint = m.top.findNode("hint")
    m.video = m.top.findNode("video")
    m.videoOverlay = m.top.findNode("videoOverlay")
    m.videoInfo = m.top.findNode("videoInfo")
    m.title = m.top.findNode("title")

    m.mode = "menu" ' menu | keys | play
    m.results = {}
    m.values = { tlsUrl: "https://firestore.googleapis.com/", textUrl: "", playUrl: "" }
    m.formats = ["auto", "hls", "dash", "mp4", "ts"]
    m.formatIndex = 0
    m.running = ""
    m.sawPlaying = false
    m.sawError = false
    m.clock = CreateObject("roTimespan")

    m.ids = ["registry", "hash", "tls", "setTls", "download", "setText", "keys", "play", "device", "results"]
    m.titles = [
        "1. Registry capacity and flush"
        "2. Hashing speed (PBKDF2 / HMAC)"
        "3a. HTTPS GET with CA bundle"
        "3b. Set HTTPS URL"
        "3c. Download text, parse, memory"
        "3d. Set text download URL"
        "4. Key events"
        "5. Playback tester"
        "6. Device info"
        "Results (all checks)"
    ]
    buildMenu()
    m.menu.observeField("itemSelected", "onMenuSelected")
    m.menu.observeField("itemFocused", "onMenuFocused")
    m.playMenu.observeField("itemSelected", "onPlayMenuSelected")

    m.video.observeField("state", "onVideoChanged")
    m.video.observeField("errorCode", "onVideoChanged")
    m.video.observeField("availableAudioTracks", "onVideoChanged")
    m.video.observeField("availableSubtitleTracks", "onVideoChanged")

    showDetail(0)
    m.menu.setFocus(true)
end sub

sub buildMenu()
    root = CreateObject("roSGNode", "ContentNode")
    for each t in m.titles
        c = root.CreateChild("ContentNode")
        c.title = t
    end for
    m.menu.content = root
end sub

sub setItemStatus(index as integer, status as string)
    c = m.menu.content.getChild(index)
    if c <> invalid then c.title = "[" + status + "] " + m.titles[index]
end sub

function indexOfId(id as string) as integer
    for i = 0 to m.ids.count() - 1
        if m.ids[i] = id then return i
    end for
    return -1
end function

function urlStateText(key as string) as string
    v = m.values[key]
    if v = "" then return "(not set)"
    return "(set, " + Len(v).ToStr() + " chars, hidden)"
end function

sub showDetail(index as integer)
    id = m.ids[index]
    if id = "results" then
        m.detail.text = allResultsText()
    else if id = "setTls" then
        m.detail.text = "Edit the HTTPS URL used by 3a. Default is a Google endpoint that answers HTTP 404 over TLS, which still proves the handshake." + chr(10) + chr(10) + "Current: " + urlStateText("tlsUrl") + chr(10) + "Held in memory only. Not logged, not saved."
    else if id = "setText" then
        m.detail.text = "Edit the URL used by 3c (your own M3U or text list of about 13,000 lines)." + chr(10) + chr(10) + "Current: " + urlStateText("textUrl") + chr(10) + "Held in memory only. Not logged, not saved."
    else if id = "keys" then
        m.detail.text = "OK starts the key monitor. Press keys; each event is listed with its code name. Press BACK three times in a row to leave. HOME is handled by the system and never arrives."
    else if id = "play" then
        m.detail.text = "OK opens the playback tester: paste your own stream URL, choose the stream format, play. Video state, errors and track field names are shown on screen."
    else if m.results[id] <> invalid then
        m.detail.text = m.results[id].status + chr(10) + chr(10) + m.results[id].text
    else
        m.detail.text = "Not run yet. Press OK."
    end if
end sub

function allResultsText() as string
    s = "Results (last run of each check)" + chr(10) + chr(10)
    for i = 0 to m.ids.count() - 1
        id = m.ids[i]
        if m.results[id] <> invalid then
            s = s + "== " + m.titles[i] + " : " + m.results[id].status + chr(10) + m.results[id].text + chr(10)
        end if
    end for
    s = s + "Checks never run are omitted."
    return s
end function

sub onMenuFocused()
    if m.mode = "menu" then showDetail(m.menu.itemFocused)
end sub

sub onMenuSelected()
    id = m.ids[m.menu.itemSelected]
    if id = "registry" or id = "hash" or id = "tls" or id = "download" or id = "device" then
        runTask(id)
    else if id = "setTls" then
        showKeyboard("HTTPS URL", "tlsUrl")
    else if id = "setText" then
        showKeyboard("Text download URL", "textUrl")
    else if id = "keys" then
        startKeys()
    else if id = "play" then
        openPlayMenu()
    else if id = "results" then
        m.detail.text = allResultsText()
        m.detail.setFocus(true)
        m.hint.text = "Scroll with UP/DOWN. BACK returns to the menu."
    end if
end sub

' ---------------------------------------------------------------- tasks

sub runTask(id as string)
    if m.running <> "" then
        m.detail.text = "Another check is still running: " + m.running
        return
    end if
    m.running = id
    m.detail.text = "Running " + id + " ... (large checks can take a while on low-end devices)"
    m.task = CreateObject("roSGNode", "SpikeTask")
    m.task.job = id
    m.task.args = { tlsUrl: m.values.tlsUrl, textUrl: m.values.textUrl }
    m.task.observeField("result", "onTaskResult")
    m.task.control = "RUN"
end sub

sub onTaskResult()
    r = m.task.result
    m.running = ""
    m.results[r.id] = { status: r.status, text: r.text }
    i = indexOfId(r.id)
    if i >= 0 then setItemStatus(i, r.status)
    if m.mode = "menu" and m.ids[m.menu.itemFocused] = r.id then showDetail(m.menu.itemFocused)
end sub

' ---------------------------------------------------------------- keyboard dialog

sub showKeyboard(title as string, key as string)
    dlg = CreateObject("roSGNode", "StandardKeyboardDialog")
    dlg.title = title
    dlg.text = m.values[key]
    dlg.buttons = ["OK", "Clear", "Cancel"]
    m.kbKey = key
    m.kbDialog = dlg
    dlg.observeFieldScoped("buttonSelected", "onKeyboardButton")
    dlg.observeFieldScoped("wasClosed", "onKeyboardClosed")
    m.top.dialog = dlg
end sub

sub onKeyboardButton()
    idx = m.kbDialog.buttonSelected
    if idx = 0 then m.values[m.kbKey] = m.kbDialog.text
    if idx = 1 then m.values[m.kbKey] = ""
    m.kbDialog.close = true
end sub

sub onKeyboardClosed()
    if m.mode = "play" or m.playMenu.visible then
        m.playMenu.setFocus(true)
        refreshPlayMenu()
    else
        m.menu.setFocus(true)
        showDetail(m.menu.itemFocused)
    end if
end sub

' ---------------------------------------------------------------- key events

sub startKeys()
    m.mode = "keys"
    m.keyLog = []
    m.keyDown = {}
    m.keyCount = 0
    m.backRun = 0
    m.sawRepeat = false
    m.menu.visible = false
    m.hint.text = "Key monitor. BACK three times to leave."
    m.clock.Mark()
    renderKeys()
    m.top.setFocus(true)
end sub

sub stopKeys()
    m.mode = "menu"
    summary = "Events: " + m.keyCount.ToStr() + ". Repeated press events while held: "
    if m.sawRepeat then summary = summary + "YES (long-press detectable by timing)" else summary = summary + "no"
    status = "INFO"
    if m.keyCount > 0 then status = "PASS"
    m.results["keys"] = { status: status, text: summary + chr(10) + "Last events:" + chr(10) + Right_(m.keyLog) }
    print "[spike] keys " + summary
    setItemStatus(indexOfId("keys"), status)
    m.menu.visible = true
    m.menu.setFocus(true)
    m.hint.text = "OK runs a check. BACK exits."
    showDetail(m.menu.itemFocused)
end sub

function Right_(lines as object) as string
    s = ""
    for each l in lines
        s = s + l + chr(10)
    end for
    return s
end function

sub renderKeys()
    m.detail.text = "Key monitor (BACK x3 to leave). Repeat seen: " + m.sawRepeat.ToStr() + chr(10) + Right_(m.keyLog)
end sub

function handleKeyMonitor(key as string, press as boolean) as boolean
    now = m.clock.TotalMilliseconds()
    m.keyCount = m.keyCount + 1
    entry = "#" + m.keyCount.ToStr() + "  " + key
    if press then
        entry = entry + "  DOWN  t=" + now.ToStr() + "ms"
        if m.keyDown[key] <> invalid then
            m.keyDown[key].repeats = m.keyDown[key].repeats + 1
            m.sawRepeat = true
            entry = entry + "  REPEAT " + m.keyDown[key].repeats.ToStr()
        else
            m.keyDown[key] = { t0: now, repeats: 0 }
        end if
        if key = "back" then m.backRun = m.backRun + 1 else m.backRun = 0
    else
        entry = entry + "  UP    t=" + now.ToStr() + "ms"
        if m.keyDown[key] <> invalid then
            entry = entry + "  held " + (now - m.keyDown[key].t0).ToStr() + "ms, repeats " + m.keyDown[key].repeats.ToStr()
            m.keyDown.delete(key)
        end if
    end if
    print "[spike] key " + entry
    m.keyLog.unshift(entry)
    while m.keyLog.count() > 18
        m.keyLog.pop()
    end while
    if m.backRun >= 3 then
        stopKeys()
    else
        renderKeys()
    end if
    return true
end function

' ---------------------------------------------------------------- playback tester

sub openPlayMenu()
    m.menu.visible = false
    m.playMenu.visible = true
    refreshPlayMenu()
    m.mode = "playmenu"
    m.playMenu.setFocus(true)
    m.hint.text = "BACK returns to the main menu."
    m.detail.text = "Paste your own stream URL (it is never logged or saved). Pick the format, then Play. During playback BACK stops and returns here. A format that does not match the stream is itself a useful result."
end sub

sub refreshPlayMenu()
    root = CreateObject("roSGNode", "ContentNode")
    for each t in ["Stream URL: " + urlStateText("playUrl"), "Format: " + m.formats[m.formatIndex], "Play", "Back to main menu"]
        c = root.CreateChild("ContentNode")
        c.title = t
    end for
    m.playMenu.content = root
end sub

sub onPlayMenuSelected()
    i = m.playMenu.itemSelected
    if i = 0 then
        showKeyboard("Stream URL", "playUrl")
    else if i = 1 then
        m.formatIndex = (m.formatIndex + 1) mod m.formats.count()
        refreshPlayMenu()
    else if i = 2 then
        startPlayback()
    else
        closePlayMenu()
    end if
end sub

sub closePlayMenu()
    m.playMenu.visible = false
    m.menu.visible = true
    m.mode = "menu"
    m.menu.setFocus(true)
    m.hint.text = "OK runs a check. BACK exits."
    showDetail(m.menu.itemFocused)
end sub

sub startPlayback()
    if m.values.playUrl = "" then
        m.detail.text = "Set the stream URL first."
        return
    end if
    content = CreateObject("roSGNode", "ContentNode")
    content.url = m.values.playUrl
    content.streamFormat = m.formats[m.formatIndex]
    content.title = "spike"
    m.mode = "play"
    m.lastPlay = { state: "", errorCode: "", text: "" }
    m.top.findNode("background").visible = false
    m.title.visible = false
    m.hint.visible = false
    m.detail.visible = false
    m.playMenu.visible = false
    m.video.visible = true
    m.videoOverlay.visible = true
    m.videoInfo.visible = true
    m.video.content = content
    m.video.control = "play"
    m.video.setFocus(true)
    renderVideo()
end sub

sub stopPlayback()
    m.video.control = "stop"
    m.video.visible = false
    m.videoOverlay.visible = false
    m.videoInfo.visible = false
    m.top.findNode("background").visible = true
    m.title.visible = true
    m.hint.visible = true
    m.detail.visible = true
    status = "INFO"
    if m.sawPlaying = true then status = "PASS"
    if m.sawError = true then status = "FAIL"
    m.results["play"] = { status: status, text: "Format selector: " + m.formats[m.formatIndex] + chr(10) + m.lastPlay.text }
    setItemStatus(indexOfId("play"), status)
    m.sawPlaying = false
    m.sawError = false
    m.playMenu.visible = true
    m.mode = "playmenu"
    refreshPlayMenu()
    m.playMenu.setFocus(true)
    m.detail.text = m.results["play"].status + chr(10) + m.results["play"].text
end sub

' Strips the owner's URL from any text before it reaches the screen or the console.
function scrub(s as string) as string
    u = m.values.playUrl
    if u = "" then return s
    out = ""
    cursor = 1
    while true
        p = Instr(cursor, s, u)
        if p = 0 then exit while
        out = out + Mid(s, cursor, p - cursor) + "<url>"
        cursor = p + Len(u)
    end while
    return out + Mid(s, cursor)
end function

function dyn(v as dynamic) as string
    if v = invalid then return "invalid"
    t = type(v)
    if t = "String" or t = "roString" then return scrub(v)
    if t = "Integer" or t = "roInt" or t = "LongInteger" or t = "Float" or t = "roFloat" then return Str(v).Trim()
    if t = "Boolean" or t = "roBoolean" then
        if v then return "true"
        return "false"
    end if
    if t = "roAssociativeArray" or t = "roArray" then return scrub(FormatJson(v))
    return "<" + t + ">"
end function

function trackText(label as string, tracks as dynamic) as string
    if tracks = invalid then return label + ": invalid" + chr(10)
    s = label + ": " + tracks.count().ToStr() + " track(s)" + chr(10)
    n = 0
    for each tr in tracks
        if n >= 4 then
            s = s + "   ..." + chr(10)
            exit for
        end if
        if type(tr) = "roAssociativeArray" then
            s = s + "   fields " + dyn(tr.Keys()) + " = " + dyn(tr) + chr(10)
        else
            s = s + "   " + dyn(tr) + chr(10)
        end if
        n = n + 1
    end for
    return s
end function

sub onVideoChanged()
    renderVideo()
end sub

sub renderVideo()
    v = m.video
    st = dyn(v.state)
    if st = "playing" then m.sawPlaying = true
    if st = "error" then m.sawError = true
    s = "state: " + st + "   format: " + m.formats[m.formatIndex] + chr(10)
    s = s + "errorCode: " + dyn(v.errorCode) + chr(10)
    s = s + "errorMsg: " + dyn(v.errorMsg) + chr(10)
    s = s + "errorStr: " + dyn(v.errorStr) + chr(10)
    s = s + "videoFormat: " + dyn(v.videoFormat) + "   audioFormat: " + dyn(v.audioFormat) + chr(10)
    s = s + trackText("availableAudioTracks", v.availableAudioTracks)
    s = s + trackText("availableSubtitleTracks", v.availableSubtitleTracks)
    s = s + "BACK stops and returns."
    m.videoInfo.text = s
    if m.lastPlay <> invalid then m.lastPlay.text = s
    print "[spike] play state=" + st + " errorCode=" + dyn(v.errorCode)
end sub

' ---------------------------------------------------------------- keys

function onKeyEvent(key as string, press as boolean) as boolean
    if m.mode = "keys" then return handleKeyMonitor(key, press)

    if m.mode = "play" then
        if key = "back" and press then
            stopPlayback()
            return true
        end if
        return false
    end if

    if not press then return false

    if key = "back" then
        if m.mode = "playmenu" then
            closePlayMenu()
            return true
        end if
        if m.detail.hasFocus() then
            m.menu.setFocus(true)
            m.hint.text = "OK runs a check. BACK exits."
            showDetail(m.menu.itemFocused)
            return true
        end if
    end if
    return false
end function

' Lets a developer pass URLs at launch (ECP: /launch/dev?textUrl=...&playUrl=...&fmt=ts) instead of typing them with
' the on-screen keyboard. Values stay in memory only and are never printed. Unknown keys are ignored.
sub onLaunchArgs()
    a = m.top.launchArgs
    if a = invalid then return
    for each k in ["tlsUrl", "textUrl", "playUrl"]
        if a[k] <> invalid and a[k] <> "" then m.values[k] = a[k]
    end for
    if a.fmt <> invalid
        for i = 0 to m.formats.Count() - 1
            if m.formats[i] = a.fmt then m.formatIndex = i
        end for
    end if
    print "[spike] launch args accepted: " + a.Keys().Count().ToStr() + " keys (values hidden)"
end sub
