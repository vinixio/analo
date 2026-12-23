sub SpecProfileRules(t as object)
    t.begin("profile-rules")
    fx = ProfTest_fixture("profile-rules.json")
    c = fx.constants
    t.eq(c.maxProfiles, Analo_ProfileRules_maxProfiles(), "max profiles matches fixture")
    t.eq(c.maxNameLength, Analo_ProfileRules_maxNameLength(), "max name length matches fixture")
    t.eq(c.avatarCount, Analo_ProfileRules_avatarCount(), "avatar count matches fixture")
    for each k in fx.normalizeName
        t.eq(k.expect, Analo_ProfileRules_normalizeName(k.raw), "normalizeName: " + k.name)
    end for
    for each k in fx.normalizeAvatar
        t.eq(k.expect, Analo_ProfileRules_normalizeAvatar(k.raw), "normalizeAvatar " + Str(k.raw).Trim())
    end for
    for each k in fx.canCreate
        t.eq(k.expect, Analo_ProfileRules_canCreate(ProfTest_pairs(k.existing), k.newName), "canCreate: " + k.name)
    end for
    for each k in fx.canDelete
        t.eq(k.expect, Analo_ProfileRules_canDelete(ProfTest_pairs(k.existing), k.target), "canDelete: " + k.name)
    end for
    ' Roku additions (no shared fixture).
    two = ProfTest_pairs([["Admin", "Administrator"], ["Kid", "Child"]])
    t.eq(true, Analo_ProfileRules_canRename(two, "Kid", "KID"), "rename to own name in other case is allowed")
    t.eq(false, Analo_ProfileRules_canRename(two, "Kid", "admin"), "rename to another profile's name is refused")
    t.eq(false, Analo_ProfileRules_canRename(two, "Kid", "  "), "blank rename refused")
    t.eq(false, Analo_ProfileRules_canChangeRole(two, "Admin", "Standard"), "last administrator cannot be demoted")
    t.eq(true, Analo_ProfileRules_canChangeRole(two, "Kid", "Administrator"), "a child can be promoted")
    t.eq(false, Analo_ProfileRules_canChangeRole(two, "Kid", "Boss"), "unknown role refused")
end sub
