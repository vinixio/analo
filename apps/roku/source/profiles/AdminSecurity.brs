' ANALO profiles: administrator PIN and in-memory admin session (stream S7a).
'
' Mirrors core/domain AdminSecurity.kt and shared/fixtures/attempt-limiter.json. The counting rule itself is
' source/domain/attemptLimiter.brs; this file composes it with the verifier and the session.
'
' Ports (plain associative array of functions, so tests inject fakes and no registry or clock is touched here):
'   storage.loadVerifier() as dynamic        verifier record, or invalid when no PIN is set
'   storage.saveVerifier(record) as boolean
'   storage.loadLimiter() as object          { failures, lockedUntilMs }
'   storage.saveLimiter(state) as boolean
'   clock() as longinteger                   milliseconds; wall clock so the lockout survives a restart
'   random() as string (optional)            32 hex characters, for the salt
'   iterations (optional integer)            iteration count for new verifiers (default PinVerifier_defaultIterations)
'   session (optional)                       { get() as longinteger, set(ms as longinteger) } holder for the session end
'   sessionMs (optional)                     admin session length, default 5 minutes (Android)
'
' The session is deliberately in memory only: a restart never keeps privileges. Nothing here logs; the PIN is only a
' function argument and is never stored.
'
' Honest boundary: the lockout is stored next to the verifier in the same Registry the household can reach with
' a developer-mode tool, and the wall clock can be set back. The PIN keeps children out; it does not protect against
' someone with access to the device (docs/ROKU.md section 6).

function Analo_AdminSecurity_create(ports as object) as object
    sec = { ports: ports, unlockedUntilLocal: 0& }
    ' The session end lives in memory; ports.session { get() as longinteger, set(ms) } lets components share it
    ' (node fields cannot carry functions, so each component builds its own AdminSecurity over the same session holder).
    sec.getUntil = function() as longinteger
        if m.ports.session <> invalid then return m.ports.session.get()
        return m.unlockedUntilLocal
    end function
    sec.setUntil = sub(ms as longinteger)
        if m.ports.session <> invalid
            m.ports.session.set(ms)
        else
            m.unlockedUntilLocal = ms
        end if
    end sub
    sec.iterations = function() as integer
        if m.ports.iterations <> invalid then return m.ports.iterations
        return PinVerifier_defaultIterations()
    end function
    sec.sessionMs = function() as longinteger
        if m.ports.sessionMs <> invalid then return m.ports.sessionMs
        return 300000&
    end function
    sec.isPinSet = function() as boolean
        return m.ports.storage.loadVerifier() <> invalid
    end function
    ' True when a protected action needs the PIN: a PIN exists and the session is not active.
    sec.requiresPin = function() as boolean
        if not m.isPinSet() then return false
        return m.ports.clock() >= m.getUntil()
    end function
    sec.lock = sub()
        m.setUntil(0&)
    end sub
    ' Extends an active session on use.
    sec.touch = sub()
        now = m.ports.clock()
        if now < m.getUntil() then m.setUntil(now + m.sessionMs())
    end sub
    sec.lockRemainingMs = function() as longinteger
        return Analo_AttemptLimiter_remainingLockMs(m.ports.storage.loadLimiter(), m.ports.clock())
    end function
    ' Result: { result: "Success"|"Wrong"|"Locked"|"NotSet", attemptsBeforeLock, remainingMs, failures, lockedUntilMs }
    sec.verify = function(pin as string) as object
        storage = m.ports.storage
        record = storage.loadVerifier()
        if record = invalid then return { result: "NotSet" }
        limiter = storage.loadLimiter()
        now = m.ports.clock()
        locked = Analo_AttemptLimiter_remainingLockMs(limiter, now)
        if locked > 0 then return m.shape("Locked", limiter, now)
        if PinVerifier_verify(pin, record) then
            limiter = Analo_AttemptLimiter_afterSuccess()
            storage.saveLimiter(limiter)
            m.setUntil(now + m.sessionMs())
            if PinVerifier_needsUpgrade(record, m.iterations()) then storage.saveVerifier(PinVerifier_create(pin, m.iterations(), m.ports.random))
            return m.shape("Success", limiter, now)
        end if
        limiter = Analo_AttemptLimiter_afterFailure(limiter, now)
        storage.saveLimiter(limiter)
        if Analo_AttemptLimiter_remainingLockMs(limiter, now) > 0 then return m.shape("Locked", limiter, now)
        return m.shape("Wrong", limiter, now)
    end function
    sec.shape = function(result as string, limiter as object, now as longinteger) as object
        return {
            result: result
            attemptsBeforeLock: Analo_AttemptLimiter_attemptsBeforeLock(limiter)
            remainingMs: Analo_AttemptLimiter_remainingLockMs(limiter, now)
            failures: limiter.failures
            lockedUntilMs: limiter.lockedUntilMs
        }
    end function
    ' Sets or changes the PIN. The caller must have authenticated first when a PIN already exists.
    sec.setPin = function(pin as string) as boolean
        if not PinPolicy_isValidFormat(pin) then return false
        record = PinVerifier_create(pin, m.iterations(), m.ports.random)
        if record.hashHex = "" then return false
        if not m.ports.storage.saveVerifier(record) then return false
        m.ports.storage.saveLimiter(Analo_AttemptLimiter_newState())
        m.setUntil(m.ports.clock() + m.sessionMs())
        return true
    end function
    return sec
end function

' Wall clock in milliseconds.
function Analo_AdminSecurity_wallClockMs() as longinteger
    dt = CreateObject("roDateTime")
    return dt.AsSeconds() * 1000& + dt.GetMilliseconds()
end function

' Registry-backed storage over an adapter (source/store/RegistryAdapter.brs interface). Own section "a_k"
' ("a_s" is the IPTV source). Keys: "pv" verifier record, "al" limiter "failures|lockedUntilMs".
' About 130 bytes; it is NOT counted by the store budget (the store module does not know this section): see the PR notes.
function Analo_AdminSecurity_registryStorage(adapter as object) as object
    st = { adapter: adapter }
    st.loadVerifier = function() as dynamic
        raw = m.adapter.read("a_k", "pv")
        if raw = invalid then return invalid
        record = PinVerifier_decode(raw)
        ' A record that exists but cannot be read fails closed: the PIN stays set and nothing verifies against it.
        if record = invalid then return { alg: "unreadable", iterations: 0, saltHex: "", hashHex: "" }
        return record
    end function
    st.saveVerifier = function(record as object) as boolean
        if not m.adapter.write("a_k", "pv", PinVerifier_encode(record)) then return false
        return m.adapter.flush()
    end function
    st.loadLimiter = function() as object
        raw = m.adapter.read("a_k", "al")
        state = Analo_AttemptLimiter_newState()
        if raw = invalid then return state
        f = raw.Split("|")
        digits = CreateObject("roRegex", "^[0-9]{1,15}$", "")
        if f.Count() = 2 and digits.IsMatch(f[0]) and digits.IsMatch(f[1])
            state.failures = f[0].ToInt()
            state.lockedUntilMs = Analo_AdminSecurity_parseLong(f[1])
        end if
        return state
    end function
    st.saveLimiter = function(state as object) as boolean
        value = state.failures.ToStr() + "|" + state.lockedUntilMs.ToStr()
        if not m.adapter.write("a_k", "al", value) then return false
        return m.adapter.flush()
    end function
    return st
end function

' Decimal digits to LongInteger without going through Float (a millisecond epoch does not fit a Float).
function Analo_AdminSecurity_parseLong(digits as string) as longinteger
    n = 0&
    for i = 1 to Len(digits)
        n = n * 10& + (Asc(Mid(digits, i, 1)) - 48)
    end for
    return n
end function
