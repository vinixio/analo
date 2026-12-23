' ANALO domain: PIN attempt limiter.
'
' Mirrors core/domain AttemptLimiter (docs/MULTIPLATFORM.md section 4): five free attempts, then a lockout that
' starts at 30 s and doubles with every further failure up to 15 min. PIN hashing and storage are out of scope
' (Phase 0 spike); this is only the counting rule, as pure functions that take the time as a parameter.
'
' State (plain associative array, persisted by the caller): { failures: integer, lockedUntilMs: longinteger }
' Times are milliseconds on any monotonic or wall clock the caller chooses, used consistently.

function Analo_AttemptLimiter_freeAttempts() as integer
    return 5
end function

function Analo_AttemptLimiter_baseLockMs() as longinteger
    return 30000&
end function

function Analo_AttemptLimiter_maxLockMs() as longinteger
    return 900000&
end function

function Analo_AttemptLimiter_newState() as object
    return { failures: 0, lockedUntilMs: 0& }
end function

' Milliseconds left on the lockout, or 0 when not locked.
function Analo_AttemptLimiter_remainingLockMs(state as object, nowMs as longinteger) as longinteger
    remaining = state.lockedUntilMs - nowMs
    if remaining < 0 then return 0&
    return remaining
end function

' State after one more failed attempt at nowMs. Returns a new state.
function Analo_AttemptLimiter_afterFailure(state as object, nowMs as longinteger) as object
    failures = state.failures + 1
    lockMs = 0&
    if failures >= Analo_AttemptLimiter_freeAttempts() then
        doublings = failures - Analo_AttemptLimiter_freeAttempts()
        if doublings > 5 then doublings = 5
        lockMs = Analo_AttemptLimiter_baseLockMs()
        for i = 1 to doublings
            lockMs = lockMs * 2
        end for
        if lockMs > Analo_AttemptLimiter_maxLockMs() then lockMs = Analo_AttemptLimiter_maxLockMs()
    end if
    lockedUntil = 0&
    if lockMs > 0 then lockedUntil = nowMs + lockMs
    return { failures: failures, lockedUntilMs: lockedUntil }
end function

' Free attempts left before the first lockout (never negative).
function Analo_AttemptLimiter_attemptsBeforeLock(state as object) as integer
    left = Analo_AttemptLimiter_freeAttempts() - state.failures
    if left < 0 then return 0
    return left
end function

' A correct PIN clears the counter.
function Analo_AttemptLimiter_afterSuccess() as object
    return Analo_AttemptLimiter_newState()
end function
