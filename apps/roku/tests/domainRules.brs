' Rules that have no shared fixture yet. The expectations are copied from the Android unit tests
' (core/domain/src/test/.../AdminSecurityTest.kt and FavoritesTest.kt), so Android stays the source of truth.

sub TestDomainRules()
    TestLimiter()
    TestFavorites()
    TestAuthorizationExtras()
    TestProgressExtras()
end sub

sub TestLimiter()
    st = Analo_AttemptLimiter_newState()
    for i = 1 to 4
        st = Analo_AttemptLimiter_afterFailure(st, 0&)
    end for
    TestEqual("limiter: four failures do not lock", 0, Analo_AttemptLimiter_remainingLockMs(st, 0&))
    TestEqual("limiter: one free attempt left", 1, Analo_AttemptLimiter_attemptsBeforeLock(st))
    st = Analo_AttemptLimiter_afterFailure(st, 0&)
    TestEqual("limiter: fifth failure locks for 30 s", 30000, st.lockedUntilMs)

    expectedLocks = [30000, 60000, 120000, 240000, 480000, 900000, 900000, 900000]
    st = Analo_AttemptLimiter_newState()
    for i = 1 to 4
        st = Analo_AttemptLimiter_afterFailure(st, 0&)
    end for
    for each expected in expectedLocks
        st = Analo_AttemptLimiter_afterFailure(st, 0&)
        TestEqual("limiter: lock after " + Str(st.failures).trim() + " failures", expected, st.lockedUntilMs)
    end for
    for i = 1 to 20
        st = Analo_AttemptLimiter_afterFailure(st, 0&)
    end for
    TestEqual("limiter: lockout is capped at 15 minutes", 900000, st.lockedUntilMs)

    locked = Analo_AttemptLimiter_afterFailure({ failures: 4, lockedUntilMs: 0& }, 1000000&)
    TestEqual("limiter: lock is relative to the supplied time", 1030000, locked.lockedUntilMs)
    TestEqual("limiter: remaining while locked", 30000, Analo_AttemptLimiter_remainingLockMs(locked, 1000000&))
    TestEqual("limiter: remaining counts down", 1000, Analo_AttemptLimiter_remainingLockMs(locked, 1029000&))
    TestEqual("limiter: remaining is zero once expired", 0, Analo_AttemptLimiter_remainingLockMs(locked, 1031000&))
    TestEqual("limiter: success clears the counter", { failures: 0, lockedUntilMs: 0 }, Analo_AttemptLimiter_afterSuccess())
    TestEqual("limiter: constants", [5, 30000, 900000], [Analo_AttemptLimiter_freeAttempts(), Analo_AttemptLimiter_baseLockMs(), Analo_AttemptLimiter_maxLockMs()])
    before = { failures: 2, lockedUntilMs: 0& }
    Analo_AttemptLimiter_afterFailure(before, 5&)
    TestEqual("limiter: input state is not modified", 2, before.failures)
end sub

sub TestFavorites()
    f = Analo_Favorites_toggle(Analo_Favorites_toggle([], "a"), "b")
    TestEqual("favorites: newest first", ["b", "a"], f)
    TestEqual("favorites: toggle removes", ["b"], Analo_Favorites_toggle(f, "a"))
    TestEqual("favorites: input is not modified", ["b", "a"], f)
    TestCheck("favorites: contains", Analo_Favorites_contains(f, "a") and not Analo_Favorites_contains(f, "z"))
    TestCheck("favorites: ids are case-sensitive", not Analo_Favorites_contains(f, "A"))

    big = []
    for i = 0 to Analo_Favorites_max() + 4
        big = Analo_Favorites_toggle(big, "x" + Str(i).trim())
    end for
    TestEqual("favorites: bounded at 500", 500, big.count())
    TestCheck("favorites: newest kept", Analo_Favorites_contains(big, "x504"))
    TestCheck("favorites: oldest dropped", not Analo_Favorites_contains(big, "x0"))

    news = { id: "news", name: "News", channels: [{ id: "n1" }, { id: "n2" }, { id: "n3" }] }
    sports = { id: "sports", name: "Sports", channels: [{ id: "s1" }, { id: "n2" }] }
    admin = { role: "Administrator" }
    child = { role: "Child" }
    open = { allowed: [], denied: [] }

    TestCheck("favorites: category is invalid when empty", Analo_Favorites_channelCategory([], admin, open, [news]) = invalid)
    TestCheck("favorites: category is invalid when nothing matches", Analo_Favorites_channelCategory(["ghost"], admin, open, [news]) = invalid)

    f = Analo_Favorites_toggle(Analo_Favorites_toggle(Analo_Favorites_toggle([], "s1"), "n2"), "n1")
    cat = Analo_Favorites_channelCategory(f, admin, open, [news, sports])
    TestEqual("favorites: category id", "analo:favorites", cat.id)
    TestEqual("favorites: catalog order, duplicates collapsed", ["n1", "n2", "s1"], TestIds(cat.channels))

    f = Analo_Favorites_toggle(Analo_Favorites_toggle([], "n1"), "n2")
    deniedN1 = { allowed: [], denied: ["n1"] }
    TestEqual("favorites: denied favorite disappears", ["n2"], TestIds(Analo_Favorites_channelCategory(f, admin, deniedN1, [news]).channels))
    TestCheck("favorites: preference retained while hidden", Analo_Favorites_contains(f, "n1"))
    TestEqual("favorites: returns when allowed again", 2, Analo_Favorites_channelCategory(f, admin, open, [news]).channels.count())

    TestCheck("favorites: restricted profile sees nothing unallowed", Analo_Favorites_channelCategory(f, child, open, [news]) = invalid)
    TestEqual("favorites: restricted profile sees allowed", ["n2"], TestIds(Analo_Favorites_channelCategory(f, child, { allowed: ["n2"], denied: [] }, [news]).channels))
    TestCheck("favorites: deny overrides allow", Analo_Favorites_channelCategory(f, child, { allowed: ["n2"], denied: ["n2"] }, [news]) = invalid)

    items = [{ id: "m1" }, { id: "m2" }, { id: "m3" }]
    f = Analo_Favorites_toggle(Analo_Favorites_toggle(Analo_Favorites_toggle([], "m1"), "m3"), "m2")
    TestEqual("favorites: select newest first, filtered", ["m2", "m1"], TestIds(Analo_Favorites_select(f, admin, { allowed: [], denied: ["m3"] }, items)))
    TestEqual("favorites: select for restricted without allow", [], Analo_Favorites_select(f, child, open, items))

    byProfile = Analo_Favorites_toggleFor({}, "p1", "a")
    byProfile = Analo_Favorites_toggleFor(byProfile, "p2", "b")
    byProfile = Analo_Favorites_toggleFor(byProfile, "p1", "c")
    TestEqual("favorites: profile one", ["c", "a"], byProfile["p1"])
    TestEqual("favorites: profile two is isolated", ["b"], byProfile["p2"])
    byProfile = Analo_Favorites_toggleFor(byProfile, "P1", "z")
    TestEqual("favorites: profile ids are case-sensitive", ["z"], byProfile["P1"])
    TestEqual("favorites: lower-case profile untouched", ["c", "a"], byProfile["p1"])
end sub

sub TestAuthorizationExtras()
    cats = [{ id: "c", name: "C", channels: [{ id: "Ab" }, { id: "aB" }] }]
    out = Analo_Authorization_filter({ role: "Child" }, { allowed: ["Ab"], denied: [] }, cats)
    TestEqual("authorization: ids differing only by case are distinct", ["Ab"], TestIds(out[0].channels))
    TestEqual("authorization: unknown role fails closed", [], Analo_Authorization_filter({ role: "Wizard" }, { allowed: [], denied: [] }, cats))
    TestEqual("authorization: missing profile fails closed", [], Analo_Authorization_filter(invalid, { allowed: [], denied: [] }, cats))
    TestCheck("authorization: invalid content id is denied", not Analo_Authorization_canAccess({ role: "Administrator" }, { allowed: [], denied: [] }, invalid))
    TestEqual("authorization: input catalog is not modified", 2, cats[0].channels.count())
    movies = [{ id: "mc", name: "M", movies: [{ id: "m1" }, { id: "m2" }] }]
    TestEqual("authorization: filterItems for movies", ["m1"], TestIds(Analo_Authorization_filterItems({ role: "Guest" }, { allowed: ["m1"], denied: [] }, movies, "movies")[0].movies))
end sub

sub TestProgressExtras()
    TestEqual("progress: interval constant", 5000, Analo_Progress_checkpointIntervalMs())
    ' Exact boundary values around 95 percent for a duration that is not a round number.
    TestEqual("progress: 95 percent of 100000", true, Analo_Progress_isComplete(95000, 100000, false))
    TestEqual("progress: just below 95 percent of 100000", false, Analo_Progress_isComplete(94999, 100000, false))
    TestEqual("progress: long durations do not overflow", true, Analo_Progress_isComplete(2500000000&, 2600000000&, false))
    TestEqual("progress: hidden defaults to visible when absent", true, Analo_Progress_shouldShowInContinueWatching({ maxPositionMs: 20000, status: "InProgress" }))
    TestEqual("progress: resume uses the record duration when none is given", { type: "Resume", positionMs: 99999 }, Analo_Progress_resumeDecision({ positionMs: 120000, maxPositionMs: 120000, durationMs: 100000, status: "InProgress", hidden: false }, invalid))
end sub

function TestIds(items as object) as object
    ids = []
    for each item in items
        ids.push(item.id)
    end for
    return ids
end function
