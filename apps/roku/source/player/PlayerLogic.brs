' ANALO player: pure logic (no SceneGraph access). Used by components/player/PlayerController.
' Mirrors core/domain CheckpointWriter, FlushReason and MediaPreferences (docs/MULTIPLATFORM.md section 4).
' Depends on source/domain (Analo_Type_*, Analo_Progress_*).

' ---------------------------------------------------------------------------------------------------------------------
' Flush reasons (parity with Android FlushReason).
' ---------------------------------------------------------------------------------------------------------------------
function Analo_FlushReason() as object
    return { Pause: "Pause", Seek: "Seek", Exit: "Exit", Lifecycle: "Lifecycle", ContentSwitch: "ContentSwitch" }
end function

' ---------------------------------------------------------------------------------------------------------------------
' Stream format guessing. Returns a Video node streamFormat: "hls" | "dash" | "mp4" | "ts" | "mkv" | "auto".
' "auto" means "leave streamFormat unset and let the device detect it". An explicit override always wins.
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_guessFormat(url as dynamic, override = invalid as dynamic) as string
    known = { hls: "hls", dash: "dash", mp4: "mp4", ts: "ts", mkv: "mkv" }
    if Analo_Type_isString(override) then
        key = LCase(override)
        if known.DoesExist(key) then return known[key]
    end if
    if not Analo_Type_isString(url) then return "auto"
    path = url
    cut = Instr(1, path, "?")
    if cut > 0 then path = Left(path, cut - 1)
    cut = Instr(1, path, "#")
    if cut > 0 then path = Left(path, cut - 1)
    path = LCase(path)
    if Right(path, 5) = ".m3u8" or Right(path, 4) = ".m3u" then return "hls"
    if Right(path, 4) = ".mpd" then return "dash"
    if Right(path, 3) = ".ts" then return "ts"
    if Right(path, 4) = ".mp4" or Right(path, 4) = ".m4v" or Right(path, 4) = ".mov" then return "mp4"
    if Right(path, 4) = ".mkv" then return "mkv"
    return "auto"
end function

' ---------------------------------------------------------------------------------------------------------------------
' Session guard: a sample is accepted only from the active session.
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_sessionAccepts(activeId as dynamic, eventId as dynamic) as boolean
    if not Analo_Type_isNumber(activeId) then return false
    if not Analo_Type_isNumber(eventId) then return false
    return activeId = eventId
end function

' ---------------------------------------------------------------------------------------------------------------------
' Sample: { sessionId, positionMs, durationMs (integer or invalid), seekable, ended }
' Converts Video node values (seconds, float) to a sample. A non-positive duration is unknown; live streams or an
' unknown duration are not seekable and are never written.
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_makeSample(sessionId as dynamic, positionSec as dynamic, durationSec as dynamic, isLive as boolean, ended as boolean) as object
    positionMs = 0
    if Analo_Type_isNumber(positionSec) and positionSec > 0 then positionMs = Int(positionSec * 1000)
    durationMs = invalid
    if Analo_Type_isNumber(durationSec) and durationSec > 0 then durationMs = Int(durationSec * 1000)
    return {
        sessionId: sessionId
        positionMs: positionMs
        durationMs: durationMs
        seekable: (not isLive) and durationMs <> invalid
        ended: ended
    }
end function

' True when the position moved by more than thresholdMs against what steady playback explains (a user seek).
function Analo_Player_isSeekJump(previousMs as dynamic, currentMs as dynamic, thresholdMs = 10000 as integer) as boolean
    if not Analo_Type_isNumber(previousMs) or not Analo_Type_isNumber(currentMs) then return false
    delta = currentMs - previousMs
    if delta < 0 then delta = -delta
    return delta > thresholdMs
end function

' ---------------------------------------------------------------------------------------------------------------------
' Progress record to write for a sample, or invalid when nothing must be written. Mirrors CheckpointWriter.write:
'  - not seekable: never written
'  - a transient zero never overwrites a valid stored position
'  - completion (95% or natural end) stores position 0 and status Completed
'  - maxPositionMs only grows; an unknown duration keeps the stored one
' existing may be invalid. Record: { profileId, contentId, positionMs, maxPositionMs, durationMs, status, lastPlayedAt, hidden }
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_buildRecord(profileId as dynamic, contentId as dynamic, existing as dynamic, sample as object, nowMs as dynamic) as dynamic
    if sample.seekable <> true then return invalid
    if sample.positionMs <= 0 and Analo_Type_isMap(existing) and Analo_Type_isNumber(existing.positionMs) and existing.positionMs > 0 then return invalid
    position = sample.positionMs
    if position < 0 then position = 0
    duration = invalid
    if Analo_Type_isNumber(sample.durationMs) and sample.durationMs > 0 then duration = sample.durationMs
    if duration = invalid and Analo_Type_isMap(existing) and Analo_Type_isNumber(existing.durationMs) then duration = existing.durationMs
    complete = Analo_Progress_isComplete(position, duration, sample.ended = true)
    maxPosition = position
    if Analo_Type_isMap(existing) and Analo_Type_isNumber(existing.maxPositionMs) and existing.maxPositionMs > maxPosition then maxPosition = existing.maxPositionMs
    stored = position
    status = "InProgress"
    if complete then
        stored = 0
        status = "Completed"
    end if
    return {
        profileId: profileId
        contentId: contentId
        positionMs: stored
        maxPositionMs: maxPosition
        durationMs: duration
        status: status
        lastPlayedAt: nowMs
        hidden: false
    }
end function

' ---------------------------------------------------------------------------------------------------------------------
' Checkpoint writer (port of CheckpointWriter). One active session at a time.
' ports: { load: function(profileId, contentId) -> record|invalid, save: function(record), nowMs: function() -> integer }
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Checkpoint_new(ports as object) as object
    w = { ports: ports, nextId: 1, session: invalid }

    ' Starts a session after flushing and closing the previous one (ContentSwitch). Returns the session id.
    w.begin = function(profileId as dynamic, contentId as dynamic) as integer
        m.flushLocked(Analo_FlushReason().ContentSwitch)
        id = m.nextId
        m.nextId = m.nextId + 1
        m.session = { id: id, profileId: profileId, contentId: contentId, lastWriteAt: invalid, latest: invalid }
        return id
    end function

    ' Periodic sample: writes at most once per checkpoint interval. Samples of another session are dropped.
    w.onSample = function(sample as object) as void
        s = m.session
        if s = invalid then return
        if not Analo_Player_sessionAccepts(s.id, sample.sessionId) then return
        s.latest = sample
        now = m.ports.nowMs()
        if s.lastWriteAt = invalid or now - s.lastWriteAt >= Analo_Progress_checkpointIntervalMs() then m.write(s, sample)
    end function

    ' Immediate write of the latest valid sample (pause, seek, exit, lifecycle).
    w.flush = function(reason as string) as void
        m.flushLocked(reason)
    end function

    ' Flushes (Exit) and closes the session.
    w.end = function() as void
        m.flushLocked(Analo_FlushReason().Exit)
        m.session = invalid
    end function

    w.flushLocked = function(reason as string) as void
        s = m.session
        if s = invalid then return
        if s.latest = invalid then return
        m.write(s, s.latest)
    end function

    w.write = function(s as object, sample as object) as void
        now = m.ports.nowMs()
        s.lastWriteAt = now
        existing = m.ports.load(s.profileId, s.contentId)
        record = Analo_Player_buildRecord(s.profileId, s.contentId, existing, sample, now)
        if record <> invalid then m.ports.save(record)
    end function

    return w
end function

' ---------------------------------------------------------------------------------------------------------------------
' Resume: the position to start from (seconds) for a content item, or 0 to start over.
' Uses the domain ResumePolicy; durationMs is usually unknown before playback and then the stored duration clamps.
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_resumeStartSec(progress as dynamic, durationMs as dynamic) as integer
    decision = Analo_Progress_resumeDecision(progress, durationMs)
    if decision.type = "Resume" then return Int(decision.positionMs / 1000)
    return 0
end function

' ---------------------------------------------------------------------------------------------------------------------
' Language and track selection. Preferences are language codes ("en", "es") or invalid (never indexes).
' Roku reports ISO 639-2 codes or names depending on the stream, so several spellings normalize to the same code.
' ---------------------------------------------------------------------------------------------------------------------
function Analo_Player_normalizeLanguage(value as dynamic) as dynamic
    if not Analo_Type_isString(value) then return invalid
    v = LCase(value)
    if v = "en" or v = "eng" or v = "english" or Left(v, 3) = "en-" or Left(v, 3) = "en_" then return "en"
    if v = "es" or v = "spa" or v = "esp" or v = "spanish" or Left(v, 3) = "es-" or Left(v, 3) = "es_" then return "es"
    if Len(v) > 0 then return v
    return invalid
end function

' Reads a field by trying several key spellings (field names of Roku track records are not confirmed on device).
function Analo_Player_trackField(track as object, names as object) as dynamic
    for each name in names
        if track.DoesExist(name) then return track[name]
    end for
    return invalid
end function

' Id used to select the track: audio uses "Track", subtitles use "TrackName" (Assumption, Phase 0 check).
function Analo_Player_trackId(track as object) as dynamic
    return Analo_Player_trackField(track, ["Track", "TrackName", "trackName", "track", "id"])
end function

function Analo_Player_trackLanguage(track as object) as dynamic
    return Analo_Player_normalizeLanguage(Analo_Player_trackField(track, ["Language", "language", "Lang"]))
end function

' Picks the first track whose language matches. Returns invalid when no preference or no match (keep the device default).
function Analo_Player_chooseAudioTrack(tracks as dynamic, language as dynamic) as dynamic
    return Analo_Player_firstMatch(tracks, language)
end function

' Subtitles: invalid language means off (returns invalid; the caller turns subtitles off).
function Analo_Player_chooseSubtitleTrack(tracks as dynamic, language as dynamic) as dynamic
    return Analo_Player_firstMatch(tracks, language)
end function

function Analo_Player_firstMatch(tracks as dynamic, language as dynamic) as dynamic
    wanted = Analo_Player_normalizeLanguage(language)
    if wanted = invalid then return invalid
    if not Analo_Type_isArray(tracks) then return invalid
    for each track in tracks
        if Analo_Type_isMap(track) then
            if Analo_Player_trackLanguage(track) = wanted then
                id = Analo_Player_trackId(track)
                if id <> invalid then return id
            end if
        end if
    end for
    return invalid
end function

' ---------------------------------------------------------------------------------------------------------------------
' Errors: small enum with locale keys (strings live in locale files, never here).
' ---------------------------------------------------------------------------------------------------------------------
function Analo_PlayerError() as object
    return { None: "None", Network: "Network", Unsupported: "Unsupported", Unavailable: "Unavailable", Unknown: "Unknown" }
end function

function Analo_PlayerError_localeKey(error as string) as string
    keys = {
        Network: "player.error.network"
        Unsupported: "player.error.unsupported"
        Unavailable: "player.error.unavailable"
        Unknown: "player.error.unknown"
    }
    if keys.DoesExist(error) then return keys[error]
    return ""
end function

' Maps Video node error data. Roku errorCode values are NOT all confirmed (Assumption, Phase 0 device check): only the
' documented family is used. httpStatus may be invalid. The raw message is never shown to the user.
function Analo_Player_mapError(errorCode as dynamic, httpStatus as dynamic) as string
    e = Analo_PlayerError()
    if Analo_Type_isNumber(httpStatus) then
        if httpStatus = 404 or httpStatus = 410 or httpStatus = 401 or httpStatus = 403 then return e.Unavailable
        if httpStatus >= 500 then return e.Network
    end if
    if Analo_Type_isNumber(errorCode) then
        if errorCode = -3 then return e.Unavailable ' Empty or invalid content list (Assumption).
        if errorCode = -5 then return e.Unsupported ' Unsupported format (Assumption).
        if errorCode = -1 or errorCode = -2 then return e.Network ' Timeout / connectivity (Assumption).
    end if
    return e.Unknown
end function
