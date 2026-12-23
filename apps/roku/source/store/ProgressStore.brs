' ANALO Roku store: bounded playback progress table (stream S3).
'
' One Registry section per profile (a_g_<profileId>) with ONE KEY PER CONTENT ITEM:
'   key   = packed content id (xt:live:123 -> "l123")
'   value = "<positionMs>,<maxPositionMs>,<durationMs or empty>,<flags>,<lastPlayedAt ms>"
'           flags = status (0 InProgress, 1 Completed) + 2 when hidden
'
' Why one key per item rather than one blob per profile: a checkpoint (every 5 s) rewrites only the item that
' changed (about 45 bytes) instead of a 4 KB string, and nothing has to be parsed to update one item. The cost is
' the per-key overhead, which is counted in the budget. Why one section per profile: listing and deleting a
' profile's progress is one GetKeyList / Delete, and profiles never see each other's keys.
'
' The store persists records; it does NOT apply the progress rules (15 s, 95 %, transient zero, session ids).
' Those belong to the domain layer, which calls put() with already-decided values.
'
' Bounds:
'   * at most cfg.maxProgressPerProfile items per profile (default 100);
'   * the global byte budget. When either would be exceeded, put() first evicts, in this order:
'       1. corrupt records, hidden or Completed items (oldest lastPlayedAt first), any profile (budget only);
'       2. the profile's own oldest InProgress item.
'     The item being written is never evicted. If eviction cannot make room the write is refused ("budget").

function AnaloStore_progressEncode(rec as Object) as Dynamic
    posStr = AnaloStore_numStr(rec.positionMs)
    mx = AnaloStore_numStr(rec.maxPositionMs)
    last = AnaloStore_numStr(rec.lastPlayedAt)
    if posStr = "" or mx = "" or last = "" then return invalid
    dur = ""
    if rec.durationMs <> invalid
        dur = AnaloStore_numStr(rec.durationMs)
        if dur = "" then return invalid
    end if
    flags = 0
    if rec.status = "Completed"
        flags = 1
    else if rec.status <> "InProgress"
        return invalid
    end if
    if rec.hidden = true then flags = flags + 2
    return posStr + "," + mx + "," + dur + "," + flags.ToStr() + "," + last
end function

function AnaloStore_progressDecode(packedId as String, value as String) as Dynamic
    f = AnaloStore_split(value, ",")
    if f.Count() <> 5 then return invalid
    posStr = AnaloStore_parseNum(f[0])
    mx = AnaloStore_parseNum(f[1])
    last = AnaloStore_parseNum(f[4])
    flags = AnaloStore_parseNum(f[3])
    dur = invalid
    if f[2] <> ""
        dur = AnaloStore_parseNum(f[2])
        if dur = invalid then return invalid
    end if
    if posStr = invalid or mx = invalid or last = invalid or flags = invalid then return invalid
    if flags > 3 then return invalid
    id = AnaloStore_unpackId(packedId)
    if id = "" then return invalid
    status = "InProgress"
    if (flags and 1) = 1 then status = "Completed"
    return {
        contentId: id,
        positionMs: posStr,
        maxPositionMs: mx,
        durationMs: dur,
        status: status,
        lastPlayedAt: last * 1&,
        hidden: (flags and 2) = 2
    }
end function

function AnaloStore_progressGet(profileId as String, contentId as String) as Dynamic
    if not AnaloStore_validProfileId(profileId) or not AnaloStore_validContentId(contentId) then return invalid
    key = AnaloStore_packId(contentId)
    v = m.ctx.adapter.read(AnaloStore_progressSection(profileId), key)
    if v = invalid then return invalid
    return AnaloStore_progressDecode(key, v)
end function

' All readable records of a profile, most recently played first.
function AnaloStore_progressList(profileId as String) as Object
    out = []
    if not AnaloStore_validProfileId(profileId) then return out
    sec = AnaloStore_progressSection(profileId)
    for each key in m.ctx.adapter.keys(sec)
        v = m.ctx.adapter.read(sec, key)
        if v <> invalid
            rec = AnaloStore_progressDecode(key, v)
            if rec <> invalid then out.Push(rec)
        end if
    end for
    ' insertion sort by lastPlayedAt descending: the table is small (<= ~100)
    for i = 1 to out.Count() - 1
        cur = out[i]
        j = i - 1
        while j >= 0
            if out[j].lastPlayedAt >= cur.lastPlayedAt then exit while
            out[j + 1] = out[j]
            j = j - 1
        end while
        out[j + 1] = cur
    end for
    return out
end function

function AnaloStore_progressCount(profileId as String) as Integer
    if not AnaloStore_validProfileId(profileId) then return 0
    return m.ctx.adapter.keys(AnaloStore_progressSection(profileId)).Count()
end function

function AnaloStore_progressRemove(profileId as String, contentId as String) as Object
    ctx = m.ctx
    if not AnaloStore_validProfileId(profileId) or not AnaloStore_validContentId(contentId) then return AnaloStore_fail("invalid")
    r = AnaloStore_unset(ctx, AnaloStore_progressSection(profileId), AnaloStore_packId(contentId))
    if not r.ok then return r
    return AnaloStore_commit(ctx)
end function

' Eviction candidates. cls 0 = corrupt/hidden/Completed, cls 1 = live InProgress.
' includeOtherProfiles adds the other profiles' cls 0 items (budget pressure only).
function AnaloStore_evictionCandidates(ctx as Object, profileId as String, skipKey as String, includeOtherProfiles as Boolean) as Object
    out = []
    adapter = ctx.adapter
    for each sec in adapter.sections()
        if Left(sec, 4) = "a_g_"
            own = (sec = AnaloStore_progressSection(profileId))
            if own or includeOtherProfiles
                for each key in adapter.keys(sec)
                    if not (own and key = skipKey)
                        v = adapter.read(sec, key)
                        if v = invalid then v = ""
                        rec = AnaloStore_progressDecode(key, v)
                        cls = 0
                        last = 0&
                        if rec <> invalid
                            last = rec.lastPlayedAt
                            if rec.status = "InProgress" and not rec.hidden then cls = 1
                        end if
                        if cls = 0 or own
                            out.Push({ section: sec, key: key, cls: cls, last: last, cost: AnaloStore_entryCost(ctx, key, v) })
                        end if
                    end if
                end for
            end if
        end if
    end for
    return out
end function

' Index of the best victim: lowest class, then oldest lastPlayedAt, then key for determinism.
function AnaloStore_pickVictim(cands as Object) as Integer
    best = -1
    for i = 0 to cands.Count() - 1
        c = cands[i]
        if best < 0
            best = i
        else
            b = cands[best]
            better = false
            if c.cls < b.cls
                better = true
            else if c.cls = b.cls
                if c.last < b.last
                    better = true
                else if c.last = b.last and c.key < b.key
                    better = true
                end if
            end if
            if better then best = i
        end if
    end for
    return best
end function

' rec = {contentId, positionMs, maxPositionMs, durationMs (invalid when unknown), status "InProgress"|"Completed",
'        lastPlayedAt (epoch ms), hidden}. Result has "evicted" (count of records removed to make room).
function AnaloStore_progressPut(profileId as String, rec as Object) as Object
    ctx = m.ctx
    if ctx.readOnly then return AnaloStore_fail("readOnly")
    if not AnaloStore_validProfileId(profileId) or not AnaloStore_validContentId(rec.contentId) then return AnaloStore_fail("invalid")
    value = AnaloStore_progressEncode(rec)
    if value = invalid then return AnaloStore_fail("invalid")
    key = AnaloStore_packId(rec.contentId)
    sec = AnaloStore_progressSection(profileId)

    existing = ctx.adapter.read(sec, key)
    if existing = value
        r = AnaloStore_ok()
        r.evicted = 0
        return r
    end if

    ' Plan evictions first; only apply them if the write then fits (no pointless data loss).
    victims = []
    count = ctx.adapter.keys(sec).Count()
    needSlots = 0
    if existing = invalid and count >= ctx.cfg.maxProgressPerProfile then needSlots = count - ctx.cfg.maxProgressPerProfile + 1
    d = AnaloStore_delta(ctx, sec, key, value)
    needBytes = 0
    if d > 0 and ctx.used + d > ctx.cfg.budgetBytes then needBytes = ctx.used + d - ctx.cfg.budgetBytes
    if needSlots > 0 or needBytes > 0
        cands = AnaloStore_evictionCandidates(ctx, profileId, key, needBytes > 0)
        freedBytes = 0
        freedSlots = 0
        while (needSlots > freedSlots or needBytes > freedBytes) and cands.Count() > 0
            i = AnaloStore_pickVictim(cands)
            c = cands[i]
            cands.Delete(i)
            victims.Push(c)
            freedBytes = freedBytes + c.cost
            if c.section = sec then freedSlots = freedSlots + 1
        end while
        if needSlots > freedSlots or needBytes > freedBytes then return AnaloStore_fail("budget")
    end if

    for each v in victims
        AnaloStore_unset(ctx, v.section, v.key)
    end for
    r = AnaloStore_set(ctx, sec, key, value)
    if not r.ok then return r
    c = AnaloStore_commit(ctx)
    c.evicted = victims.Count()
    return c
end function
