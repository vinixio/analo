' Specs for source/player/PlayerLogic.brs, using fake ports. Host-side only: the Video node is not exercised.

function PlayerFakePorts() as object
    p = { now: 1000000&, store: {}, saves: [] }
    p.nowMs = function() as longinteger
        return m.now
    end function
    p.load = function(profileId as dynamic, contentId as dynamic) as dynamic
        key = profileId + "/" + contentId
        if m.store.DoesExist(key) then return m.store[key]
        return invalid
    end function
    p.save = function(record as object) as void
        m.store[record.profileId + "/" + record.contentId] = record
        m.saves.Push(record)
    end function
    return p
end function

function PlayerSample(id as integer, posSec as float, durSec as float) as object
    return Analo_Player_makeSample(id, posSec, durSec, false, false)
end function

sub SpecFormat(t as object)
    t.begin("format")
    t.eq("hls", Analo_Player_guessFormat("http://h/live/a.m3u8?token=x.ts", invalid), "m3u8 with query")
    t.eq("ts", Analo_Player_guessFormat("http://h/live/u/p/1234.ts", invalid), "raw ts")
    t.eq("dash", Analo_Player_guessFormat("http://h/a.MPD", invalid), "mpd case-insensitive")
    t.eq("mp4", Analo_Player_guessFormat("http://h/movie/u/p/9.mp4", invalid), "mp4")
    t.eq("mkv", Analo_Player_guessFormat("http://h/movie/9.mkv", invalid), "mkv")
    t.eq("auto", Analo_Player_guessFormat("http://h/stream/9", invalid), "no extension is auto")
    t.eq("auto", Analo_Player_guessFormat(invalid, invalid), "invalid url")
    t.eq("hls", Analo_Player_guessFormat("http://h/x.ts", "HLS"), "explicit override wins")
    t.eq("hls", Analo_Player_guessFormat("http://h/x.m3u8", "bogus"), "unknown override falls back to guess")
end sub

sub SpecSessionAndCheckpoint(t as object)
    t.begin("checkpoint")
    ports = PlayerFakePorts()
    w = Analo_Checkpoint_new(ports)
    id1 = w.begin("p1", "c1")
    t.ok(Analo_Player_sessionAccepts(id1, id1), "same session accepted")
    t.ok(not Analo_Player_sessionAccepts(id1, id1 + 1), "other session rejected")
    t.ok(not Analo_Player_sessionAccepts(invalid, id1), "no session rejects")

    w.onSample(PlayerSample(id1, 20.0, 600.0))
    t.eq(1, ports.saves.Count(), "first sample writes")
    ports.now = ports.now + 3000
    w.onSample(PlayerSample(id1, 23.0, 600.0))
    t.eq(1, ports.saves.Count(), "throttled inside 5 s")
    ports.now = ports.now + 2000
    w.onSample(PlayerSample(id1, 25.0, 600.0))
    t.eq(2, ports.saves.Count(), "writes at 5 s")
    t.eq(25000, ports.store["p1/c1"].positionMs, "stored position")

    ports.now = ports.now + 1000
    w.onSample(PlayerSample(id1, 26.0, 600.0))
    w.flush(Analo_FlushReason().Pause)
    t.eq(3, ports.saves.Count(), "pause flush writes inside throttle window")
    t.eq(26000, ports.store["p1/c1"].positionMs, "flushed position")

    ' Content switch: the old item is flushed, then stale samples of the old session are dropped.
    w.onSample(PlayerSample(id1, 40.0, 600.0))
    id2 = w.begin("p1", "c2")
    t.eq(40000, ports.store["p1/c1"].positionMs, "ContentSwitch flushed the previous item")
    before = ports.saves.Count()
    ports.now = ports.now + 60000
    w.onSample(PlayerSample(id1, 99.0, 600.0))
    t.eq(before, ports.saves.Count(), "stale session sample writes nothing")
    t.eq(40000, ports.store["p1/c1"].positionMs, "old item untouched by stale sample")
    w.onSample(PlayerSample(id2, 30.0, 300.0))
    t.eq(30000, ports.store["p1/c2"].positionMs, "new session writes its own key")

    w.end()
    before = ports.saves.Count()
    w.onSample(PlayerSample(id2, 50.0, 300.0))
    w.flush(Analo_FlushReason().Exit)
    t.eq(before, ports.saves.Count(), "nothing after end")

    ' Flush with no sample yet writes nothing.
    ports2 = PlayerFakePorts()
    w2 = Analo_Checkpoint_new(ports2)
    w2.begin("p", "c")
    w2.flush(Analo_FlushReason().Exit)
    t.eq(0, ports2.saves.Count(), "no sample, no write")
end sub

sub SpecRecord(t as object)
    t.begin("record")
    ports = PlayerFakePorts()
    w = Analo_Checkpoint_new(ports)
    id = w.begin("p", "c")
    w.onSample(PlayerSample(id, 100.0, 1000.0))
    ports.now = ports.now + 6000
    ' Transient zero never erases valid progress.
    w.onSample(PlayerSample(id, 0.0, 1000.0))
    t.eq(100000, ports.store["p/c"].positionMs, "transient zero ignored")
    ' Zero with no stored progress is a valid first record.
    ports2 = PlayerFakePorts()
    w2 = Analo_Checkpoint_new(ports2)
    id2 = w2.begin("p", "z")
    w2.onSample(PlayerSample(id2, 0.0, 1000.0))
    t.eq(0, ports2.store["p/z"].positionMs, "first zero with nothing stored is written")
    ' maxPositionMs only grows.
    ports.now = ports.now + 6000
    w.onSample(PlayerSample(id, 50.0, 1000.0))
    t.eq(50000, ports.store["p/c"].positionMs, "rewind stores new position")
    t.eq(100000, ports.store["p/c"].maxPositionMs, "max position kept")
    ' Unknown duration keeps the stored one and never completes.
    ports.now = ports.now + 6000
    w.onSample(Analo_Player_makeSample(id, 60.0, invalid, false, false))
    t.eq(1000000, ports.store["p/c"].durationMs, "stored duration kept")
    ' Live and unknown-duration streams are never written.
    ports3 = PlayerFakePorts()
    w3 = Analo_Checkpoint_new(ports3)
    id3 = w3.begin("p", "live")
    w3.onSample(Analo_Player_makeSample(id3, 120.0, 0.0, true, false))
    w3.onSample(Analo_Player_makeSample(id3, 120.0, invalid, false, false))
    t.eq(0, ports3.saves.Count(), "live and unknown duration not written")
    ' Completion at 95 percent and at natural end.
    ports.now = ports.now + 6000
    w.onSample(PlayerSample(id, 950.0, 1000.0))
    t.eq("Completed", ports.store["p/c"].status, "95 percent completes")
    t.eq(0, ports.store["p/c"].positionMs, "completed resets position")
    ports4 = PlayerFakePorts()
    w4 = Analo_Checkpoint_new(ports4)
    id4 = w4.begin("p", "e")
    w4.onSample(Analo_Player_makeSample(id4, 10.0, 1000.0, false, true))
    t.eq("Completed", ports4.store["p/e"].status, "natural end completes")
    t.ok(not ports4.store["p/e"].hidden, "record not hidden")
    t.ok(Analo_Player_isSeekJump(10000, 90000), "big jump is a seek")
    t.ok(not Analo_Player_isSeekJump(10000, 11000), "steady playback is not a seek")
end sub

sub SpecResume(t as object)
    t.begin("resume")
    inProgress = { status: "InProgress", positionMs: 125000, durationMs: 600000, maxPositionMs: 125000, hidden: false }
    t.eq(125, Analo_Player_resumeStartSec(inProgress, invalid), "resumes in seconds")
    t.eq(0, Analo_Player_resumeStartSec(invalid, invalid), "no progress starts over")
    t.eq(0, Analo_Player_resumeStartSec({ status: "InProgress", positionMs: 5000, durationMs: 600000 }, invalid), "under 15 s starts over")
    t.eq(0, Analo_Player_resumeStartSec({ status: "Completed", positionMs: 0, durationMs: 600000 }, invalid), "completed starts over")
    t.eq(59, Analo_Player_resumeStartSec({ status: "InProgress", positionMs: 900000, durationMs: 60000 }, invalid), "clamped to duration")
end sub

sub SpecTracks(t as object)
    t.begin("tracks")
    audio = [
        { Track: "a0", Language: "fra", Name: "French" }
        { Track: "a1", Language: "spa", Name: "Spanish" }
        { Track: "a2", Language: "eng", Name: "English" }
    ]
    t.eq("a2", Analo_Player_chooseAudioTrack(audio, "en"), "en matches eng")
    t.eq("a1", Analo_Player_chooseAudioTrack(audio, "es"), "es matches spa")
    t.eq(invalid, Analo_Player_chooseAudioTrack(audio, invalid), "no preference keeps device default")
    t.eq(invalid, Analo_Player_chooseAudioTrack(audio, "de"), "no match keeps device default")
    t.eq(invalid, Analo_Player_chooseAudioTrack(invalid, "en"), "no track list")
    subs = [
        { TrackName: "s0", Language: "en-US" }
        { TrackName: "s1", Language: "es" }
    ]
    t.eq("s0", Analo_Player_chooseSubtitleTrack(subs, "en"), "en-US matches en")
    t.eq("s1", Analo_Player_chooseSubtitleTrack(subs, "ES"), "case-insensitive")
    t.eq(invalid, Analo_Player_chooseSubtitleTrack(subs, invalid), "no subtitle preference means off")
end sub

sub SpecErrors(t as object)
    t.begin("errors")
    e = Analo_PlayerError()
    t.eq(e.Unavailable, Analo_Player_mapError(invalid, 404), "404 unavailable")
    t.eq(e.Network, Analo_Player_mapError(invalid, 503), "5xx network")
    t.eq(e.Unsupported, Analo_Player_mapError(-5, invalid), "-5 unsupported")
    t.eq(e.Unknown, Analo_Player_mapError(-99, invalid), "other unknown")
    t.eq("player.error.unsupported", Analo_PlayerError_localeKey(e.Unsupported), "locale key")
    t.eq("", Analo_PlayerError_localeKey("None"), "no key for None")
end sub
