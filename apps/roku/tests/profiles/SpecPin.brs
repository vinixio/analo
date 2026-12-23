sub SpecPinVerifier(t as object)
    t.begin("pin-verifier")
    t.eq(true, PinPolicy_isValidFormat("1234"), "4 digits valid")
    t.eq(true, PinPolicy_isValidFormat("12345678"), "8 digits valid")
    t.eq(false, PinPolicy_isValidFormat("123"), "3 digits invalid")
    t.eq(false, PinPolicy_isValidFormat("123456789"), "9 digits invalid")
    t.eq(false, PinPolicy_isValidFormat("12a4"), "non digits invalid")
    t.eq(true, PinVerifier_constantTimeEquals("abc", "abc"), "equal strings")
    t.eq(false, PinVerifier_constantTimeEquals("abc", "abd"), "different strings")
    t.eq(false, PinVerifier_constantTimeEquals("abc", "abcd"), "different lengths")
    salt = "000102030405060708090a0b0c0d0e0f"
    ' Printed so tests/run-profiles.mjs can compare with Node's crypto.pbkdf2Sync.
    print "PBKDF2 1234 " + salt + " 1 " + PinVerifier_pbkdf2Hex("1234", salt, 1)
    print "PBKDF2 1234 " + salt + " 50 " + PinVerifier_pbkdf2Hex("1234", salt, 50)
    rec = PinVerifier_create("4321", 5, function() as string
        return "000102030405060708090a0b0c0d0e0f"
    end function)
    t.eq(true, PinVerifier_verify("4321", rec), "correct PIN verifies")
    t.eq(false, PinVerifier_verify("4322", rec), "wrong PIN fails")
    t.eq(64, Len(rec.hashHex), "hash is 32 bytes of hex")
    enc = PinVerifier_encode(rec)
    t.eq(false, Instr(1, enc, "4321") > 0, "encoded record does not contain the PIN")
    dec = PinVerifier_decode(enc)
    t.eq(true, dec <> invalid and PinVerifier_verify("4321", dec), "record round-trips")
    t.eq(5, dec.iterations, "iterations stored in the record")
    t.eq(true, PinVerifier_needsUpgrade(dec, 10), "fewer iterations needs upgrade")
    t.eq(false, PinVerifier_needsUpgrade(dec, 5), "same iterations needs no upgrade")
    t.eq(true, PinVerifier_decode("x|y") = invalid, "malformed record rejected")
    rec.alg = "future-alg"
    t.eq(false, PinVerifier_verify("4321", rec), "unknown algorithm never verifies")
end sub

sub SpecAttemptLimiterFixture(t as object)
    t.begin("attempt-limiter-fixture")
    fx = ProfTest_fixture("attempt-limiter.json")
    t.eq(fx.constants.freeAttempts, Analo_AttemptLimiter_freeAttempts(), "free attempts match fixture")
    t.eq(fx.constants.baseLockMs, Analo_AttemptLimiter_baseLockMs(), "base lock matches fixture")
    t.eq(fx.constants.maxLockMs, Analo_AttemptLimiter_maxLockMs(), "max lock matches fixture")
    for each cs in fx.cases
        clk = { now: 0& }
        ports = ProfTest_ports(clk)
        sec = Analo_AdminSecurity_create(ports)
        sec.setPin(fx.pin)
        ports.storage.limiter = { failures: 0, lockedUntilMs: 0& }
        i = 0
        for each s in cs.steps
            i = i + 1
            clk.now = s.atMs * 1&
            r = sec.verify(s.pin)
            e = s.expect
            label = cs.name + " step " + Str(i).Trim()
            t.eq(e.result, r.result, label + " result")
            t.eq(e.failures, r.failures, label + " failures")
            t.eq(e.lockedUntilMs, r.lockedUntilMs, label + " lockedUntilMs")
            if e.DoesExist("attemptsBeforeLock") then t.eq(e.attemptsBeforeLock, r.attemptsBeforeLock, label + " attemptsBeforeLock")
            if e.DoesExist("remainingMs") then t.eq(e.remainingMs, r.remainingMs, label + " remainingMs")
        end for
    end for
end sub

sub SpecAdminSecurity(t as object)
    t.begin("admin-security")
    clk = { now: 1000000& }
    ports = ProfTest_ports(clk)
    sec = Analo_AdminSecurity_create(ports)
    t.eq(false, sec.isPinSet(), "no PIN at start")
    t.eq(false, sec.requiresPin(), "no PIN, nothing required")
    t.eq("NotSet", sec.verify("1234").result, "verify without PIN is NotSet")
    t.eq(false, sec.setPin("12"), "short PIN refused")
    t.eq(true, sec.setPin("1234"), "valid PIN set")
    t.eq(false, sec.requiresPin(), "setting the PIN opens the session")
    clk.now = clk.now + 300001&
    t.eq(true, sec.requiresPin(), "session expires after 5 minutes")
    sec.verify("1234")
    t.eq(false, sec.requiresPin(), "correct PIN opens the session")
    sec.lock()
    t.eq(true, sec.requiresPin(), "lock() closes the session")
    ' Upgrade after a correct PIN when the stored record is weaker than the target.
    ports.iterations = 8
    sec.verify("1234")
    t.eq(8, ports.storage.verifier.iterations, "record re-hashed with the new iteration count")
    t.eq(true, PinVerifier_verify("1234", ports.storage.verifier), "upgraded record still verifies")
    ' Registry-backed storage survives a restart and holds no plain PIN.
    fake = AnaloFake_new()
    st = Analo_AdminSecurity_registryStorage(fake)
    p2 = { storage: st, clockBox: clk, iterations: 3, clock: ports.clock }
    s2 = Analo_AdminSecurity_create(p2)
    s2.setPin("2468")
    for i = 1 to 5
        clk.now = 1700000000000& + i
        s2.verify("0000")
    end for
    again = Analo_AdminSecurity_create({ storage: Analo_AdminSecurity_registryStorage(fake.restart()), clockBox: clk, clock: ports.clock })
    t.eq(true, again.lockRemainingMs() > 0, "lockout survives a restart (wall-clock milliseconds)")
    t.eq("Locked", again.verify("2468").result, "correct PIN refused while locked")
    dump = FormatJson(fake.restart().read("a_k", "pv"))
    t.eq(false, Instr(1, dump, "2468") > 0, "registry record does not contain the PIN")
    t.eq(true, PinVerifier_decode(fake.restart().read("a_k", "pv")) <> invalid, "registry record decodes")
    fake.write("a_k", "pv", "garbage")
    fake.flush()
    broken = Analo_AdminSecurity_create({ storage: Analo_AdminSecurity_registryStorage(fake), clockBox: clk, clock: ports.clock })
    t.eq(true, broken.isPinSet(), "an unreadable record keeps the PIN set (fails closed)")
end sub
