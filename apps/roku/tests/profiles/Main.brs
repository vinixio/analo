sub Main()
    t = AnaloTest_new()
    SpecProfileRules(t)
    SpecPinVerifier(t)
    SpecAttemptLimiterFixture(t)
    SpecAdminSecurity(t)
    SpecPinFlow(t)
    SpecGrid(t)
    SpecManager(t)
    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

function ProfTest_fixture(name as string) as object
    text = ReadAsciiFile("ext1:/" + name)
    json = invalid
    if text <> "" then json = ParseJson(text)
    if json = invalid then
        print "FAIL fixture :: " + name + " missing or invalid"
        return {}
    end if
    return json
end function

function ProfTest_pairs(existing as object) as object
    out = []
    for each pr in existing
        out.Push({ id: pr[0], name: pr[0], role: pr[1] })
    end for
    return out
end function

' In-memory ports for AdminSecurity.
function ProfTest_ports(clockBox as object) as object
    st = { verifier: invalid, limiter: { failures: 0, lockedUntilMs: 0& } }
    st.loadVerifier = function() as dynamic
        return m.verifier
    end function
    st.saveVerifier = function(r as object) as boolean
        m.verifier = r
        return true
    end function
    st.loadLimiter = function() as object
        return { failures: m.limiter.failures, lockedUntilMs: m.limiter.lockedUntilMs }
    end function
    st.saveLimiter = function(s as object) as boolean
        m.limiter = s
        return true
    end function
    return { storage: st, clockBox: clockBox, iterations: 4, random: function() as string
        return "000102030405060708090a0b0c0d0e0f"
    end function, clock: function() as longinteger
        return m.clockBox.now
    end function }
end function
