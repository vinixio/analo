' Runs the shared fixtures (shared/fixtures, the same files the Android ConformanceTest reads) against the BrightScript
' domain. The assertions mirror core/providers/src/test/.../conformance/ConformanceTest.kt.
' m3u.json is not covered here: the M3U parser is a separate stream (S2).

sub TestAuthorizationFixtures()
    fixture = TestLoadFixture("authorization.json")
    TestCheck("authorization: contract name", fixture.contract = "authorization")
    catalog = fixture.catalog
    cases = fixture.cases
    TestCheck("authorization: fixture has cases", type(cases) = "roArray" and cases.count() > 0)
    for each c in cases
        profile = { role: c.role }
        policy = { allowed: c.allowed, denied: c.denied }
        actual = Analo_Authorization_filter(profile, policy, catalog)

        ' Android compares maps (category id -> channel ids), so category key order is not part of the contract;
        ' channel order inside a category is. Categories must also keep catalog order.
        expectedKeys = []
        for each category in catalog
            if c.visible.doesExist(category.id) then expectedKeys.push(category.id)
        end for
        actualKeys = []
        actualMap = {}
        for each category in actual
            actualKeys.push(category.id)
            ids = []
            for each channel in category.channels
                ids.push(channel.id)
            end for
            actualMap[category.id] = ids
        end for
        TestEqual("authorization: " + c.name + " (categories)", expectedKeys, actualKeys)
        for each key in expectedKeys
            TestEqual("authorization: " + c.name + " (" + key + ")", c.visible[key], actualMap[key])
        end for

        if c.doesExist("notVisible") then
            for each id in c.notVisible
                TestCheck("authorization: " + c.name + " (" + id + " not accessible)", not Analo_Authorization_canAccess(profile, policy, id))
            end for
        end if
    end for
end sub

sub TestProgressFixtures()
    fixture = TestLoadFixture("progress.json")
    TestCheck("progress: contract name", fixture.contract = "progress")
    constants = fixture.constants
    TestEqual("progress: checkpointIntervalMs", constants.checkpointIntervalMs, Analo_Progress_checkpointIntervalMs())
    TestEqual("progress: minVisibleMs", constants.minVisibleMs, Analo_Progress_minVisibleMs())
    ' The fixture number is parsed as Float or Double depending on the runtime, so compare with a tolerance.
    diff = Abs(constants.completeFraction * 1.0# - Analo_Progress_completeFraction())
    TestCheck("progress: completeFraction", diff < 0.000001, "difference " + Str(diff))

    for each c in fixture.isComplete
        TestEqual("isComplete: " + c.name, c.expect, Analo_Progress_isComplete(c.positionMs, c.durationMs, c.ended))
    end for
    for each c in fixture.continueWatching
        TestEqual("continueWatching: " + c.name, c.expect, Analo_Progress_shouldShowInContinueWatching(c.progress))
    end for
    for each c in fixture.resume
        actual = Analo_Progress_resumeDecision(c.progress, c.durationMs)
        TestEqual("resume: " + c.name, c.expect, actual)
    end for
    TestCheck("progress: fixture has cases", fixture.isComplete.count() > 0 and fixture.continueWatching.count() > 0 and fixture.resume.count() > 0)
end sub
