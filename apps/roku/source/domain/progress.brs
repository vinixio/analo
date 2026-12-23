' ANALO domain: playback progress rules.
'
' Mirrors core/domain ProgressRules and ResumePolicy (docs/MULTIPLATFORM.md section 4). The thresholds are the ones
' implemented on Android; the PRD still calls them provisional until tuned on devices.
'
' Progress record (plain associative array):
'   { positionMs, maxPositionMs, durationMs (integer or invalid), status: "InProgress" | "Completed", hidden: boolean }
' Times are milliseconds. An unknown duration (invalid) is never "watched".

function Analo_Progress_checkpointIntervalMs() as integer
    return 5000
end function

function Analo_Progress_minVisibleMs() as integer
    return 15000
end function

' Double on purpose: the comparison uses the same IEEE double arithmetic as the Android code.
function Analo_Progress_completeFraction() as double
    return 0.95#
end function

' Complete at 95 percent or at natural end. Unknown or zero duration is never complete.
function Analo_Progress_isComplete(positionMs as dynamic, durationMs as dynamic, ended as boolean) as boolean
    if ended then return true
    if not Analo_Type_isNumber(durationMs) then return false
    if durationMs <= 0 then return false
    return Analo_Progress_toDouble(positionMs) >= Analo_Progress_toDouble(durationMs) * Analo_Progress_completeFraction()
end function

' Continue Watching shows a record that is not hidden, still in progress and reached the minimum at its furthest point.
function Analo_Progress_shouldShowInContinueWatching(progress as dynamic) as boolean
    if not Analo_Type_isMap(progress) then return false
    if progress.hidden = true then return false
    if progress.status <> "InProgress" then return false
    if not Analo_Type_isNumber(progress.maxPositionMs) then return false
    return progress.maxPositionMs >= Analo_Progress_minVisibleMs()
end function

' What the player does when opening content. progress may be invalid.
' Returns { type: "FromStart" } or { type: "Resume", positionMs: <integer> }.
' Completed or barely-started content starts over; the resume position is clamped to [0, duration - 1].
function Analo_Progress_resumeDecision(progress as dynamic, durationMs as dynamic) as object
    fromStart = { type: "FromStart" }
    if not Analo_Type_isMap(progress) then return fromStart
    if progress.status = "Completed" then return fromStart
    if not Analo_Type_isNumber(progress.positionMs) then return fromStart
    if progress.positionMs < Analo_Progress_minVisibleMs() then return fromStart
    position = progress.positionMs
    limit = durationMs
    if not Analo_Type_isNumber(limit) then limit = progress.durationMs
    if Analo_Type_isNumber(limit) and limit > 0 then
        if position > limit - 1 then position = limit - 1
        if position < 0 then position = 0
    end if
    return { type: "Resume", positionMs: position }
end function


function Analo_Progress_toDouble(value as dynamic) as double
    return value * 1.0#
end function
