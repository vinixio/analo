function SpecNewStore(budget = 0 as Integer, fake = invalid as Dynamic) as Object
    if fake = invalid then fake = AnaloFake_new()
    cfg = {}
    if budget > 0 then cfg.budgetBytes = budget
    store = AnaloStore_open(fake, cfg)
    store.fake = fake
    return store
end function

function SpecReopen(store as Object, budget = 0 as Integer) as Object
    return SpecNewStore(budget, store.fake.restart())
end function

function SpecProfile(id as String, role = "Standard" as String) as Object
    return { id: id, name: "Name " + id, role: role, avatar: 3, startScreen: "Movies" }
end function

sub SpecProfiles(t as Object)
    t.begin("profiles")
    s = SpecNewStore()
    t.eq([], s.profiles.list(), "starts empty")
    t.ok(s.profiles.save(SpecProfile("admin", "Administrator")).ok, "save admin")
    t.ok(s.profiles.save({ id: "c1", name: "Kid; A|B,C%", role: "Child", avatar: 0, startScreen: "Live" }).ok, "save child with separators in name")
    s2 = SpecReopen(s)
    list = s2.profiles.list()
    t.eq(2, list.Count(), "persisted across restart (flush after write)")
    t.eq("Kid; A|B,C%", s2.profiles.get("c1").name, "name with separators round trips")
    t.eq("Child", s2.profiles.get("c1").role, "role")
    t.eq("Live", s2.profiles.get("c1").startScreen, "start screen")
    t.eq(3, s2.profiles.get("admin").avatar, "avatar")
    t.ok(s2.profiles.get("nope") = invalid, "unknown profile")
    s2.profiles.save({ id: "admin", name: "Renamed", role: "Administrator", avatar: 1, startScreen: "Series" })
    t.eq(2, s2.profiles.list().Count(), "save replaces by id")
    t.eq("Renamed", s2.profiles.get("admin").name, "replaced name")
    t.ok(not s2.profiles.save({ id: "x y", name: "n", role: "Child", avatar: 0, startScreen: "Live" }).ok, "bad id refused")
    t.ok(not s2.profiles.save({ id: "x", name: "n", role: "King", avatar: 0, startScreen: "Live" }).ok, "bad role refused")
    t.ok(not s2.profiles.save({ id: "x", name: "n", role: "Child", avatar: 0, startScreen: "Home" }).ok, "bad start screen refused")

    s3 = SpecNewStore()
    for i = 1 to 8
        t.ok(s3.profiles.save(SpecProfile("p" + i.ToStr())).ok, "save profile " + i.ToStr())
    end for
    r = s3.profiles.save(SpecProfile("p9"))
    t.ok(not r.ok and r.reason = "limit", "ninth profile refused")

    ' removing a profile removes all of its data
    s4 = SpecNewStore()
    s4.profiles.save(SpecProfile("p1"))
    s4.profiles.save(SpecProfile("p2"))
    s4.favorites.set("p1", ["xt:live:1"])
    s4.policy.set("p1", ["xt:live:1"], [])
    s4.media.set("p1", { audioLanguage: "es", subtitleLanguage: invalid })
    s4.progress.put("p1", SpecRecord("xt:vod:1", 20000, 1000))
    s4.favorites.set("p2", ["xt:live:2"])
    before = s4.budget.usage().usedBytes
    s4.profiles.remove("p1")
    t.eq(1, s4.profiles.list().Count(), "profile removed")
    t.eq([], s4.favorites.get("p1"), "favorites removed with profile")
    t.eq(0, s4.progress.count("p1"), "progress removed with profile")
    t.eq(["xt:live:2"], s4.favorites.get("p2"), "other profile untouched")
    t.ok(s4.budget.usage().usedBytes < before, "budget shrinks")
    t.eq(s4.budget.usage().usedBytes, s4.budget.recount().usedBytes, "incremental estimate equals a fresh recount")
end sub

sub SpecPolicy(t as Object)
    t.begin("policy")
    s = SpecNewStore()
    t.eq({ allowed: [], denied: [] }, s.policy.get("c1"), "empty policy")
    allowed = ["xt:live:1", "xt:live:2", "xt:vod:5", "m3u:abcdef0123456789", "xt:live:1"]
    t.ok(s.policy.set("c1", allowed, ["xt:series:9"]).ok, "set policy")
    s2 = SpecReopen(s)
    p = s2.policy.get("c1")
    t.eq(["xt:live:1", "xt:live:2", "xt:vod:5", "m3u:abcdef0123456789"], p.allowed, "allowed deduplicated, order kept, persisted")
    t.eq(["xt:series:9"], p.denied, "denied persisted")
    t.eq({ allowed: [], denied: [] }, s2.policy.get("c2"), "profiles are isolated")
    t.ok(not s2.policy.set("bad id", [], []).ok, "bad profile id refused")
    t.ok(not s2.policy.set("c1", [""], []).ok, "empty content id refused")

    ' too big: refused and the previous policy stays intact (never truncated)
    tiny = SpecNewStore(260)
    t.ok(tiny.policy.set("c1", ["xt:live:1"], ["xt:live:2"]).ok, "small policy fits")
    big = []
    for i = 1 to 200
        big.Push("xt:live:" + i.ToStr())
    end for
    r = tiny.policy.set("c1", big, ["xt:live:2"])
    t.ok(not r.ok and r.reason = "budget", "oversized policy refused")
    t.eq({ allowed: ["xt:live:1"], denied: ["xt:live:2"] }, tiny.policy.get("c1"), "previous policy kept intact")
end sub

sub SpecFavorites(t as Object)
    t.begin("favorites")
    s = SpecNewStore()
    t.eq([], s.favorites.get("p1"), "empty")
    r = s.favorites.toggle("p1", "xt:live:1")
    t.ok(r.ok and r.favorite, "toggle adds")
    s.favorites.toggle("p1", "xt:vod:2")
    s.favorites.toggle("p1", "m3u:aaaaaaaaaaaaaaaa")
    t.eq(["m3u:aaaaaaaaaaaaaaaa", "xt:vod:2", "xt:live:1"], s.favorites.get("p1"), "newest first")
    r = s.favorites.toggle("p1", "xt:vod:2")
    t.ok(r.ok and not r.favorite, "toggle removes")
    t.eq(["m3u:aaaaaaaaaaaaaaaa", "xt:live:1"], SpecReopen(s).favorites.get("p1"), "persisted")
    t.eq([], s.favorites.get("p2"), "isolated per profile")

    ids = []
    for i = 1 to 520
        ids.Push("xt:live:" + i.ToStr())
    end for
    s2 = SpecNewStore(1000000)
    t.ok(s2.favorites.set("p1", ids).ok, "set long list")
    t.eq(500, s2.favorites.get("p1").Count(), "cut to 500")
    t.eq("xt:live:1", s2.favorites.get("p1")[0], "newest (first) kept")
    t.eq("xt:live:500", s2.favorites.get("p1")[499], "oldest beyond 500 dropped")
    s2.favorites.toggle("p1", "xt:vod:new")
    t.eq(500, s2.favorites.get("p1").Count(), "toggle at the cap keeps 500")
    t.eq("xt:vod:new", s2.favorites.get("p1")[0], "new favorite is newest")

    tiny = SpecNewStore(120)
    t.ok(tiny.favorites.set("p1", ["xt:live:1"]).ok, "fits")
    r = tiny.favorites.set("p1", ids)
    t.ok(not r.ok and r.reason = "budget", "does not fit: refused")
    t.eq(["xt:live:1"], tiny.favorites.get("p1"), "old list kept")
end sub

sub SpecMedia(t as Object)
    t.begin("media")
    s = SpecNewStore()
    d = s.media.get("p1")
    t.ok(d.audioLanguage = invalid and d.subtitleLanguage = invalid, "defaults: device audio, subtitles off")
    t.ok(s.media.set("p1", { audioLanguage: "es", subtitleLanguage: "en" }).ok, "set")
    t.ok(s.media.set("p2", { audioLanguage: invalid, subtitleLanguage: "es" }).ok, "set with null audio")
    s2 = SpecReopen(s)
    t.eq("es", s2.media.get("p1").audioLanguage, "audio persisted")
    t.eq("en", s2.media.get("p1").subtitleLanguage, "subtitle persisted")
    t.ok(s2.media.get("p2").audioLanguage = invalid, "null audio persisted")
    t.eq("es", s2.media.get("p2").subtitleLanguage, "p2 subtitle")
    t.ok(not s2.media.set("p1", { audioLanguage: "English", subtitleLanguage: invalid }).ok, "free text refused")
    t.ok(not s2.media.set("p1", { audioLanguage: "e|s", subtitleLanguage: invalid }).ok, "separator refused")
end sub

sub SpecSource(t as Object)
    t.begin("source")
    s = SpecNewStore()
    t.ok(s.source.get() = invalid, "no source at first")
    t.eq("none", s.source.describe(), "describe none")
    cfg = { type: "xtream", server: "https://tv.example.test:8443/", username: "alice", password: "s3cret-pw" }
    t.ok(s.source.set(cfg).ok, "set xtream")
    s2 = SpecReopen(s)
    got = s2.source.get()
    t.eq("xtream", got.type, "type")
    t.eq("s3cret-pw", got.password, "password round trips")
    t.eq("https://tv.example.test:8443/", got.server, "server")
    d = s2.source.describe()
    t.eq("xtream https://tv.example.test:8443", d, "describe keeps scheme, host and port only")
    t.ok(Instr(1, d, "alice") = 0 and Instr(1, d, "s3cret") = 0, "describe has no credentials")

    ' secrets only in the sensitive section
    leak = false
    sensitive = 0
    for each sec in s2.fake.sections()
        for each key in s2.fake.keys(sec)
            v = s2.fake.read(sec, key)
            if Instr(1, v, "s3cret") > 0 or Instr(1, v, "alice") > 0
                if AnaloStore_isSensitiveSection(sec) then sensitive = sensitive + 1 else leak = true
            end if
        end for
    end for
    t.ok(not leak and sensitive > 0, "credentials exist only in the sensitive section")
    t.ok(AnaloStore_isSensitiveSection("a_s") and not AnaloStore_isSensitiveSection("a.p.x"), "sensitive section marking")

    t.ok(s2.source.set({ type: "m3u", url: "http://user:pw@pl.example.test/list.m3u?token=abc" }).ok, "set m3u replaces")
    t.eq("m3u", s2.source.get().type, "now m3u")
    t.ok(s2.source.get().password = invalid, "xtream fields gone")
    d = s2.source.describe()
    t.eq("m3u http://pl.example.test", d, "describe drops user info, path and token")
    t.ok(not s2.source.set({ type: "m3u", url: "ftp://x" }).ok, "non-http refused")
    t.ok(not s2.source.set({ type: "xtream", server: "https://h", username: "", password: "p" }).ok, "missing username refused")
    t.eq("m3u", s2.source.get().type, "failed set keeps previous source")
    t.ok(s2.source.clear().ok, "clear")
    t.ok(s2.source.get() = invalid, "cleared")
    t.eq(0, s2.fake.keys("a_s").Count(), "section emptied")

    tiny = SpecNewStore(60)
    r = tiny.source.set(cfg)
    t.ok(not r.ok and r.reason = "budget", "does not fit: refused")
    t.ok(tiny.source.get() = invalid, "no half-written source left")
end sub
