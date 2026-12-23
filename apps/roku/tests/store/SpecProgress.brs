function SpecRecord(contentId as String, lastPlayed as Dynamic, position = 20000 as Integer, status = "InProgress" as String, hidden = false as Boolean) as Object
    return { contentId: contentId, positionMs: position, maxPositionMs: position, durationMs: 600000, status: status, lastPlayedAt: lastPlayed, hidden: hidden }
end function

sub SpecProgress(t as Object)
    t.begin("progress")
    s = SpecNewStore()
    rec = { contentId: "xt:vod:42", positionMs: 120000, maxPositionMs: 300000, durationMs: invalid, status: "InProgress", lastPlayedAt: 1766000000123&, hidden: true }
    r = s.progress.put("p1", rec)
    t.ok(r.ok, "put")
    got = SpecReopen(s).progress.get("p1", "xt:vod:42")
    t.eq("xt:vod:42", got.contentId, "content id")
    t.eq(120000, got.positionMs, "position")
    t.eq(300000, got.maxPositionMs, "furthest position kept separately")
    t.ok(got.durationMs = invalid, "unknown duration stays unknown")
    t.eq("InProgress", got.status, "status")
    t.ok(got.hidden, "hidden flag")
    t.eq("1766000000123", got.lastPlayedAt.ToStr().Trim(), "lastPlayedAt keeps millisecond precision")
    s.progress.put("p1", SpecRecord("xt:episode:7", 1766000000500&, 590000, "Completed"))
    t.eq("Completed", s.progress.get("p1", "xt:episode:7").status, "completed status")
    t.ok(not s.progress.get("p1", "xt:episode:7").hidden, "not hidden")
    t.ok(s.progress.get("p2", "xt:vod:42") = invalid, "profiles are isolated")
    t.eq(2, s.progress.count("p1"), "count")
    t.eq("xt:episode:7", s.progress.list("p1")[0].contentId, "list is newest first")

    ' unchanged put does not touch the Registry
    flushes = s.fake.flushes
    writes = s.fake.writes
    s.progress.put("p1", SpecRecord("xt:episode:7", 1766000000500&, 590000, "Completed"))
    t.ok(s.fake.flushes = flushes and s.fake.writes = writes, "identical record: no write, no flush")
    s.progress.put("p1", SpecRecord("xt:episode:7", 1766000009999&, 590000, "Completed"))
    t.eq(flushes + 1, s.fake.flushes, "changed record: exactly one flush")

    t.ok(not s.progress.put("p1", { contentId: "xt:vod:1", positionMs: -5, maxPositionMs: 0, durationMs: 5, status: "InProgress", lastPlayedAt: 1&, hidden: false }).ok, "negative position refused")
    t.ok(not s.progress.put("p1", SpecRecord("xt:vod:1", 1&, 5, "Paused")).ok, "unknown status refused")
    t.ok(s.progress.remove("p1", "xt:vod:42").ok and s.progress.get("p1", "xt:vod:42") = invalid, "remove")

    ' per-profile cap: hidden/completed first, then the oldest in-progress
    c = SpecNewStore(1000000)
    c.progress.put("p1", SpecRecord("xt:vod:1", 100&))
    c.progress.put("p1", SpecRecord("xt:vod:2", 200&))
    c.progress.put("p1", SpecRecord("xt:vod:3", 300&, 20000, "Completed"))
    c.progress.put("p1", SpecRecord("xt:vod:4", 400&, 20000, "InProgress", true))
    c.progress.put("p1", SpecRecord("xt:vod:5", 500&))
    cap = AnaloStore_open(c.fake, { maxProgressPerProfile: 5, budgetBytes: 1000000 })
    r = cap.progress.put("p1", SpecRecord("xt:vod:6", 600&))
    t.ok(r.ok and r.evicted = 1, "put at cap evicts one")
    t.ok(cap.progress.get("p1", "xt:vod:3") = invalid, "oldest completed evicted first")
    t.ok(cap.progress.get("p1", "xt:vod:4") <> invalid, "hidden kept for now")
    cap.progress.put("p1", SpecRecord("xt:vod:7", 700&))
    t.ok(cap.progress.get("p1", "xt:vod:4") = invalid, "then the hidden item")
    cap.progress.put("p1", SpecRecord("xt:vod:8", 800&))
    t.ok(cap.progress.get("p1", "xt:vod:1") = invalid, "then the oldest in-progress")
    t.ok(cap.progress.get("p1", "xt:vod:2") <> invalid, "newer in-progress kept")
    t.eq(5, cap.progress.count("p1"), "never above the cap")
    r = cap.progress.put("p1", SpecRecord("xt:vod:8", 900&, 30000))
    t.ok(r.ok and r.evicted = 0, "updating an existing item never evicts")
    t.eq(5, cap.progress.count("p1"), "still at the cap")

    ' corrupt records are the first to go
    adapter = AnaloFake_new()
    adapter.write("a_g_p1", "l1", "garbage")
    adapter.write("a_g_p1", "l2", "20000,20000,600000,0,200")
    adapter.write("a_g_p1", "l3", "20000,20000,600000,0,300")
    cs = AnaloStore_open(adapter, { maxProgressPerProfile: 3, budgetBytes: 1000000 })
    t.eq(2, cs.progress.list("p1").Count(), "corrupt record skipped by list")
    cs.progress.put("p1", SpecRecord("xt:live:9", 400&))
    t.ok(adapter.read("a_g_p1", "l1") = invalid, "corrupt record evicted first")
    t.ok(adapter.read("a_g_p1", "l2") <> invalid, "valid records kept")

    ' budget pressure: other profiles' completed items go before this profile's in-progress items
    b = SpecNewStore(1000000)
    b.progress.put("p2", SpecRecord("xt:vod:10", 50&, 20000, "Completed"))
    b.progress.put("p2", SpecRecord("xt:vod:11", 60&))
    b.progress.put("p1", SpecRecord("xt:vod:12", 70&))
    used = b.budget.recount().usedBytes
    tight = AnaloStore_open(b.fake, { budgetBytes: used + 10 })
    r = tight.progress.put("p1", SpecRecord("xt:vod:13", 80&))
    t.ok(r.ok and r.evicted >= 1, "evicts to stay inside the budget")
    t.ok(tight.progress.get("p2", "xt:vod:10") = invalid, "other profile's completed item evicted")
    t.ok(tight.progress.get("p2", "xt:vod:11") <> invalid, "other profile's in-progress item kept")
    t.ok(tight.budget.usage().usedBytes <= used + 10, "estimate stays within the budget")

    ' nothing evictable: refused, nothing lost
    n = SpecNewStore(1000000)
    n.progress.put("p2", SpecRecord("xt:vod:20", 50&))
    used = n.budget.recount().usedBytes
    full = AnaloStore_open(n.fake, { budgetBytes: used + 5 })
    r = full.progress.put("p1", SpecRecord("xt:vod:21", 80&))
    t.ok(not r.ok and r.reason = "budget", "refused when nothing can be evicted")
    t.ok(full.progress.get("p2", "xt:vod:20") <> invalid, "other profile's in-progress item never evicted for another profile")
end sub

sub SpecBudget(t as Object)
    t.begin("budget")
    s = SpecNewStore(200)
    u = s.budget.usage()
    t.eq(200, u.budgetBytes, "budget reported")
    t.eq("ok", u.level, "ok when low")
    s.profiles.save(SpecProfile("p1"))
    s.profiles.save(SpecProfile("p2"))
    s.favorites.set("p1", ["xt:live:1", "xt:live:2", "xt:live:3", "xt:live:4"])
    u = s.budget.usage()
    t.ok(u.usedBytes > 0 and u.usedBytes <= 200, "usage grows with writes")
    t.eq(200 - u.usedBytes, u.freeBytes, "free bytes")
    t.eq(u.usedBytes, s.budget.recount().usedBytes, "incremental estimate equals a fresh recount")
    lvl = AnaloStore_open(s.fake, { budgetBytes: s.budget.usage().usedBytes + 5 }).budget.usage().level
    t.eq("warn", lvl, "warn near the limit")
    lvl = AnaloStore_open(s.fake, { budgetBytes: s.budget.usage().usedBytes }).budget.usage().level
    t.eq("full", lvl, "full at the limit")

    ' a write that would exceed the budget is refused and changes nothing
    before = s.budget.usage().usedBytes
    s = AnaloStore_open(s.fake, { budgetBytes: before + 10 })
    r = s.profiles.save({ id: "p3", name: "A really quite long profile name here", role: "Child", avatar: 1, startScreen: "Live" })
    t.ok(not r.ok and r.reason = "budget", "refused over budget")
    t.eq(before, s.budget.usage().usedBytes, "refused write leaves usage unchanged")
    t.eq(2, s.profiles.list().Count(), "refused write stored nothing")
    t.ok(s.profiles.save({ id: "p1", name: "N", role: "Standard", avatar: 3, startScreen: "Movies" }).ok, "shrinking an existing record is allowed")

    ' a platform write failure is reported, not swallowed
    f = AnaloFake_new(20)
    low = AnaloStore_open(f, {})
    r = low.favorites.set("p1", ["xt:live:111111", "xt:live:222222", "xt:live:333333"])
    t.ok(not r.ok and r.reason = "write", "platform refusal reported")

    ' schema from a newer app version: read-only, nothing overwritten
    g = AnaloFake_new()
    g.write("a_m", "v", "9")
    g.write("a_m", "pl", "x")
    ro = AnaloStore_open(g, {})
    t.ok(ro.isReadOnly(), "newer schema opens read-only")
    r = ro.profiles.save(SpecProfile("p1"))
    t.ok(not r.ok and r.reason = "readOnly", "writes refused")
    t.eq("x", g.read("a_m", "pl"), "data untouched")

    ' orphaned sections are counted
    h = AnaloFake_new()
    h.write("a_g_ghost", "l1", "1,1,1,0,1")
    t.ok(AnaloStore_open(h, {}).budget.usage().usedBytes > 0, "orphan section counted in usage")
    h.write("other.app", "k", "v")
    t.eq(AnaloStore_open(h, {}).budget.usage().usedBytes, AnaloStore_open(h, {}).budget.recount().usedBytes, "foreign sections ignored")
end sub

' Worst case from the S3 brief: 5 profiles, 500 favorites each, progress for 100 items. The printed INFO lines
' are the numbers quoted in apps/roku/README.md.
sub SpecWorstCase(t as Object)
    t.begin("worst-case")
    scenarios = [
        { name: "Xtream ids (6 digits), progress 100 items total", fav: "xt", perProfile: 20, profiles: 5 },
        { name: "Xtream ids (6 digits), progress 100 items per profile", fav: "xt", perProfile: 100, profiles: 5 },
        { name: "M3U ids (16 hex), progress 100 items total", fav: "m3u", perProfile: 20, profiles: 5 }
    ]
    for each sc in scenarios
        f = AnaloFake_new()
        store = AnaloStore_open(f, { budgetBytes: 10000000, maxProgressPerProfile: 100 })
        for p = 1 to sc.profiles
            pid = "11111111-2222-3333-4444-55555555555" + p.ToStr()
            store.profiles.save({ id: pid, name: "Family member " + p.ToStr(), role: "Child", avatar: p, startScreen: "Live" })
            ids = []
            for i = 1 to 500
                if sc.fav = "xt"
                    ids.Push("xt:live:" + (100000 + i * 7).ToStr())
                else
                    ids.Push(SpecM3uId(i * 65537 + 11))
                end if
            end for
            store.favorites.set(pid, ids)
            store.policy.set(pid, ["xt:live:100007", "xt:live:100014", "xt:vod:200001"], ["xt:live:100021"])
            store.media.set(pid, { audioLanguage: "es", subtitleLanguage: "en" })
            for i = 1 to sc.perProfile
                store.progress.put(pid, SpecRecord("xt:vod:" + (200000 + i * 13).ToStr(), 1766000000000& + i, 3600000 + i * 1000))
            end for
        end for
        store.source.set({ type: "xtream", server: "https://provider.example.test:8080", username: "household", password: "passw0rd1234" })
        used = store.budget.recount().usedBytes
        t.info(sc.name + ": estimated " + used.ToStr() + " bytes uncompressed (" + Int(used * 100 / 24576).ToStr() + "% of the 24576-byte default budget, " + Int(used * 100 / 32768).ToStr() + "% of 32768 if zlib did nothing)")
        t.ok(used > 0, "measured: " + sc.name)
        if sc.fav = "xt" and sc.perProfile = 20
            sums = { meta: 0, profile: 0, progress: 0, source: 0 }
            for each sec in f.sections()
                cost = AnaloStore_sectionCost(store.ctx, sec)
                for each key in f.keys(sec)
                    cost = cost + AnaloStore_entryCost(store.ctx, key, f.read(sec, key))
                end for
                if Left(sec, 4) = "a_p_"
                    sums.profile = sums.profile + cost
                else if Left(sec, 4) = "a_g_"
                    sums.progress = sums.progress + cost
                else if sec = "a_s"
                    sums.source = sums.source + cost
                else
                    sums.meta = sums.meta + cost
                end if
            end for
            t.info("breakdown (first scenario): profiles list+meta " + sums.meta.ToStr() + ", per-profile sections (favorites, policy, media) " + sums.profile.ToStr() + ", progress " + sums.progress.ToStr() + ", source " + sums.source.ToStr())
        end if
    end for

    ' per-record sizes
    f = AnaloFake_new()
    store = AnaloStore_open(f, { budgetBytes: 10000000 })
    before = store.budget.recount().usedBytes
    store.progress.put("p1", SpecRecord("xt:vod:200013", 1766000000000&, 3600000))
    one = store.budget.recount().usedBytes
    store.progress.put("p1", SpecRecord("xt:vod:200026", 1766000000001&, 3600000))
    t.info("one progress record: " + (store.budget.recount().usedBytes - one).ToStr() + " bytes (key + value + overhead)")
    store.favorites.set("p1", ["xt:live:100007"])
    base = store.budget.recount().usedBytes
    store.favorites.set("p1", ["xt:live:100007", "xt:live:100014"])
    t.info("one Xtream favorite: " + (store.budget.recount().usedBytes - base).ToStr() + " bytes")
    base = store.budget.recount().usedBytes
    store.favorites.set("p1", ["xt:live:100007", "xt:live:100014", "m3u:0123456789abcdef"])
    t.info("one M3U favorite: " + (store.budget.recount().usedBytes - base).ToStr() + " bytes")

    ' with the default budget the guard keeps the total under it
    f = AnaloFake_new()
    store = AnaloStore_open(f, {})
    refused = 0
    for p = 1 to 5
        pid = "p" + p.ToStr()
        ids = []
        for i = 1 to 500
            ids.Push(SpecM3uId(i * 65537 + p * 7919))
        end for
        if not store.favorites.set(pid, ids).ok then refused = refused + 1
    end for
    t.ok(refused > 0 and store.budget.usage().usedBytes <= 24576, "default budget refuses what does not fit instead of overflowing")
    t.info("M3U favorites, 5 profiles x 500, default budget: " + refused.ToStr() + " of 5 lists refused, usage " + store.budget.usage().usedBytes.ToStr() + " bytes")
end sub

' 16 lowercase hex characters, like the Android M3U fingerprint.
function SpecM3uId(n as Integer) as String
    a = Right("00000000" + StrI(n, 16), 8)
    b = Right("00000000" + StrI(n * 3 + 1, 16), 8)
    return "m3u:" + a + b
end function
