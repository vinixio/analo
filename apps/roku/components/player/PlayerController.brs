' PlayerController: thin SceneGraph glue over source/player/PlayerLogic.brs. Cannot run on the host test runner.

sub init()
    m.video = m.top.findNode("video")
    m.timer = m.top.findNode("checkpointTimer")
    m.writer = invalid
    m.sessionId = invalid
    m.contentId = invalid
    m.isLive = false
    m.lastPositionMs = invalid
    m.tracksApplied = false
    m.video.observeField("state", "onVideoState")
    m.video.observeField("position", "onVideoPosition")
    m.video.observeField("availableAudioTracks", "onTracksChanged")
    m.video.observeField("availableSubtitleTracks", "onTracksChanged")
    m.timer.observeField("fire", "onCheckpointTimer")
end sub

function ensureWriter() as boolean
    if m.writer <> invalid then return true
    ports = m.top.ports
    usable = Analo_Type_isMap(ports)
    if usable then usable = ports.load <> invalid and ports.save <> invalid and ports.nowMs <> invalid
    ' S10: function values do not survive a node field, so without usable ports the controller builds its own.
    if not usable then ports = AnaloApp_playerPorts()
    m.ports = ports
    m.writer = Analo_Checkpoint_new(ports)
    return true
end function

sub onContentSet()
    item = m.top.content
    if not Analo_Type_isMap(item) then return
    if not ensureWriter() then
        failWith("Unknown")
        return
    end if
    ' begin() flushes the previous item under ContentSwitch before the new session exists.
    m.sessionId = m.writer.begin(item.profileId, item.id)
    m.contentId = item.id
    m.isLive = item.isLive = true
    m.lastPositionMs = invalid
    m.tracksApplied = false
    m.top.errorKind = "None"
    m.top.errorLocaleKey = ""

    node = CreateObject("roSGNode", "ContentNode")
    node.id = item.id
    node.url = item.url
    node.title = item.title
    format = Analo_Player_guessFormat(item.url, item.streamFormat)
    if format <> "auto" then node.streamFormat = format
    if not m.isLive then
        progress = m.ports.load(item.profileId, item.id)
        startSec = Analo_Player_resumeStartSec(progress, invalid)
        if item.startOver = true then startSec = 0
        if startSec > 0 then node.playStart = startSec
    end if
    m.video.content = node
    m.video.control = "play"
    m.timer.control = "start"
end sub

' True when a Video callback belongs to the item this controller is on (stale callbacks are dropped).
function isCurrentVideo() as boolean
    if m.sessionId = invalid then return false
    node = m.video.content
    if node = invalid then return false
    return node.id = m.contentId
end function

function currentSample(ended as boolean) as object
    return Analo_Player_makeSample(m.sessionId, m.video.position, m.video.duration, m.isLive, ended)
end function

sub onVideoState()
    state = m.video.state
    m.top.playerState = state
    if not isCurrentVideo() then return
    if state = "paused" then
        m.writer.onSample(currentSample(false))
        m.writer.flush(Analo_FlushReason().Pause)
    else if state = "finished" then
        m.writer.onSample(currentSample(true))
        m.writer.flush(Analo_FlushReason().Exit)
        m.timer.control = "stop"
    else if state = "error" then
        m.timer.control = "stop"
        failWith(Analo_Player_mapError(m.video.errorCode, m.video.httpStatusCode))
    end if
end sub

sub onVideoPosition()
    if not isCurrentVideo() then return
    if m.video.state <> "playing" and m.video.state <> "paused" then return
    sample = currentSample(false)
    if Analo_Player_isSeekJump(m.lastPositionMs, sample.positionMs) then
        m.writer.onSample(sample)
        m.writer.flush(Analo_FlushReason().Seek)
    else
        m.writer.onSample(sample)
    end if
    m.lastPositionMs = sample.positionMs
    m.top.positionSec = m.video.position
    if m.video.duration > 0 then m.top.durationSec = m.video.duration
end sub

sub onCheckpointTimer()
    if not isCurrentVideo() then return
    if m.video.state = "playing" then m.writer.onSample(currentSample(false))
end sub

sub onCommand()
    cmd = m.top.command
    if m.writer = invalid then return
    if cmd = "pause" then
        m.video.control = "pause"
    else if cmd = "resume" then
        m.video.control = "resume"
    else if cmd = "stop" then
        stopPlayback(Analo_FlushReason().Exit)
    else if cmd = "lifecycle" then
        if isCurrentVideo() then m.writer.onSample(currentSample(false))
        m.writer.flush(Analo_FlushReason().Lifecycle)
    else if Left(cmd, 5) = "seek:" then
        seconds = Val(Mid(cmd, 6))
        m.video.seek = seconds
        m.lastPositionMs = Int(seconds * 1000)
        m.writer.flush(Analo_FlushReason().Seek) ' Latest sample is the pre-seek point; the next sample follows.
    end if
end sub

sub stopPlayback(reason as string)
    m.timer.control = "stop"
    if isCurrentVideo() then m.writer.onSample(currentSample(false))
    m.writer.flush(reason)
    m.writer.end()
    m.video.control = "stop"
    m.sessionId = invalid
    m.contentId = invalid
    m.top.playerState = "idle"
end sub

sub onTracksChanged()
    audio = m.video.availableAudioTracks
    subs = m.video.availableSubtitleTracks
    if audio <> invalid then m.top.audioTracks = audio
    if subs <> invalid then m.top.subtitleTracks = subs
    if m.tracksApplied then return
    if audio = invalid or audio.count() = 0 then return
    m.tracksApplied = true
    ' Preferences apply once per item. A temporary override via trackRequest is never written back here.
    pickAudio = Analo_Player_chooseAudioTrack(audio, m.top.audioLanguage)
    if pickAudio <> invalid then m.video.audioTrack = pickAudio
    pickSub = Analo_Player_chooseSubtitleTrack(subs, m.top.subtitleLanguage)
    if pickSub <> invalid then
        m.video.globalCaptionMode = "On"
        m.video.subtitleTrack = pickSub
    else
        m.video.globalCaptionMode = "Off"
    end if
end sub

sub onTrackRequest()
    req = m.top.trackRequest
    if not Analo_Type_isMap(req) then return
    if req.kind = "audio" and req.id <> invalid then
        m.video.audioTrack = req.id
    else if req.kind = "subtitle" then
        if req.id = invalid or req.id = "" then
            m.video.globalCaptionMode = "Off"
        else
            m.video.globalCaptionMode = "On"
            m.video.subtitleTrack = req.id
        end if
    end if
    m.top.selectedTrack = req
end sub

sub failWith(kind as string)
    m.top.errorKind = kind
    m.top.errorLocaleKey = Analo_PlayerError_localeKey(kind)
end sub
