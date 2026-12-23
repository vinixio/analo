sub SpecCodec(t as Object)
    t.begin("codec")
    t.eq("a%2Cb%3Bc%7Cd%25e", AnaloStore_escape("a,b;c|d%e"), "escape separators")
    t.eq("a,b;c|d%e", AnaloStore_unescape(AnaloStore_escape("a,b;c|d%e")), "escape round trip")
    t.eq(["a", "", "b"], AnaloStore_split("a,,b", ","), "split keeps empty fields")
    t.eq([], AnaloStore_split("", ","), "split of empty string is empty")
    t.eq("a;b", AnaloStore_join(["a", "b"], ";"), "join")

    ids = ["xt:live:123", "xt:vod:9", "xt:series:77", "xt:episode:5", "m3u:0123456789abcdef", "other:thing,with;seps|and%", "xt:live:"]
    for each id in ids
        t.eq(id, AnaloStore_unpackId(AnaloStore_packId(id)), "id round trip " + id)
    end for
    t.eq("l123", AnaloStore_packId("xt:live:123"), "known prefix is compacted")
    t.eq("m0123456789abcdef", AnaloStore_packId("m3u:0123456789abcdef"), "m3u prefix is compacted")
    t.eq(ids, AnaloStore_unpackIdList(AnaloStore_packIdList(ids)), "id list round trip")
    t.eq("", AnaloStore_unpackId("?zzz"), "unknown tag decodes to empty")

    t.eq(0, AnaloStore_parseNum("0"), "parse zero")
    t.eq(123456789, AnaloStore_parseNum("123456789"), "parse nine digits")
    t.eq("1766000000123", AnaloStore_parseNum("1766000000123").ToStr().Trim(), "parse 13-digit timestamp exactly")
    t.ok(AnaloStore_parseNum("12a") = invalid, "reject non digits")
    t.ok(AnaloStore_parseNum("") = invalid, "reject empty")
    t.ok(AnaloStore_parseNum("-5") = invalid, "reject negative")
    t.eq("1766000000123", AnaloStore_numStr(1766000000123&), "format long")
    t.eq("42", AnaloStore_numStr(42), "format integer")
    t.eq("", AnaloStore_numStr(-1), "negative has no encoding")
    t.eq("", AnaloStore_numStr("7"), "string is not a number")

    t.eq(5, AnaloStore_byteLength("hello"), "ASCII byte length")
    t.eq(2, AnaloStore_byteLength(Chr(233)), "two-byte character")
    t.ok(AnaloStore_validProfileId("a1-B_2"), "profile id charset")
    t.ok(not AnaloStore_validProfileId("a b"), "profile id rejects space")
    t.ok(not AnaloStore_validProfileId(""), "profile id rejects empty")
    t.ok(not AnaloStore_validProfileId("a.b"), "profile id rejects dot")
end sub
