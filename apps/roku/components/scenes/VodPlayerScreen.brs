sub init()
    t = AnaloUi_tokens()
    m.tokens = t
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    m.player = m.top.findNode("player")
    m.status = m.top.findNode("status")
    m.status.width = t.safe.width
    m.status.translation = [t.safe.x, t.screen.height / 2 - 40]
    m.status.color = t.colors.textPrimary
    m.paused = false
    m.player.observeField("playerState", "onPlayerState")
    m.player.observeField("errorKind", "onPlayerError")
    m.top.setFocus(true)
end sub

sub onRequest()
    r = m.top.request
    if r = invalid or r.url = invalid or r.url = "" then
        showError("player.error.unavailable")
        return
    end if
    m.paused = false
    m.status.visible = false
    m.top.errorKey = ""
    ' Do not focus the Video node: Roku would open its own overlay on the options key.
    m.top.setFocus(true)
    m.player.content = { profileId: r.profileId, id: r.id, url: r.url, title: r.title, startOver: r.startOver = true, streamFormat: r.streamFormat, isLive: false }
end sub

sub onPlayerState()
    s = m.player.playerState
    m.top.playerState = s
    if s = "finished" then m.top.backRequested = true
end sub

sub onPlayerError()
    if m.player.errorKind <> "None" and m.player.errorKind <> "" then showError(m.player.errorLocaleKey)
end sub

sub showError(key as String)
    m.top.errorKey = key
    m.status.text = AnaloUi_tr(key)
    m.status.visible = true
end sub

sub stopPlayback()
    m.player.command = "stop"
end sub

sub seekBy(deltaSec as Integer)
    target = m.player.positionSec + deltaSec
    if target < 0 then target = 0
    dur = m.player.durationSec
    if dur > 0 and target > dur then target = dur
    m.player.command = "seek:" + Str(target).Trim()
end sub

sub togglePause()
    if m.paused then
        m.player.command = "resume"
        m.status.visible = false
    else
        m.player.command = "pause"
        m.status.text = AnaloUi_tr("app_player_paused")
        m.status.visible = true
    end if
    m.paused = not m.paused
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return key = "back" or key = "OK" or key = "left" or key = "right" or key = "play" or key = "rewind" or key = "fastforward" or key = "replay"
    return handleKey(key)
end function

function handleKey(key as String) as Boolean
    if key = "back" then
        stopPlayback()
        m.top.backRequested = true
        return true
    else if key = "OK" or key = "play" then
        togglePause()
        return true
    else if key = "left" or key = "rewind" or key = "replay" then
        seekBy(-10)
        return true
    else if key = "right" or key = "fastforward" then
        seekBy(10)
        return true
    end if
    return false
end function
