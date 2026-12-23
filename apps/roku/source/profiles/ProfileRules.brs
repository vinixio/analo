' ANALO profiles: profile management invariants (stream S7a).
'
' Mirrors core/domain ProfileRules.kt and shared/fixtures/profile-rules.json. Pure functions, no registry and no UI.
' A profile is an associative array with at least { id, name, role } (role: Administrator, Standard, Child, Guest).
' Beyond the Android rules, this file adds canRename and canChangeRole, which follow the same two principles
' (unique names ignoring case; the last Administrator is never lost). Android has no rename or role-change screen.

function Analo_ProfileRules_maxProfiles() as integer
    return 8
end function

function Analo_ProfileRules_maxNameLength() as integer
    return 24
end function

function Analo_ProfileRules_avatarCount() as integer
    return 8
end function

function Analo_ProfileRules_normalizeAvatar(raw as dynamic) as integer
    if Analo_Type_isNumber(raw)
        n = Int(raw)
        if n >= 0 and n < Analo_ProfileRules_avatarCount() then return n
    end if
    return 0
end function

' Trim, collapse inner whitespace to one space, cut to 24 characters.
function Analo_ProfileRules_normalizeName(raw as string) as string
    re = CreateObject("roRegex", "\s+", "")
    collapsed = re.ReplaceAll(raw.Trim(), " ")
    return Left(collapsed, Analo_ProfileRules_maxNameLength())
end function

function Analo_ProfileRules_nameTaken(existing as object, normalized as string, exceptId as string) as boolean
    for each p in existing
        if p.id <> exceptId and LCase(p.name) = LCase(normalized) then return true
    end for
    return false
end function

function Analo_ProfileRules_canCreate(existing as object, name as string) as boolean
    n = Analo_ProfileRules_normalizeName(name)
    if n = "" then return false
    if existing.Count() >= Analo_ProfileRules_maxProfiles() then return false
    return not Analo_ProfileRules_nameTaken(existing, n, "")
end function

function Analo_ProfileRules_adminCount(existing as object) as integer
    count = 0
    for each p in existing
        if p.role = "Administrator" then count = count + 1
    end for
    return count
end function

function Analo_ProfileRules_find(existing as object, id as string) as dynamic
    for each p in existing
        if p.id = id then return p
    end for
    return invalid
end function

' The last administrator can never be removed; a profile that is not in the list cannot be removed.
function Analo_ProfileRules_canDelete(existing as object, targetId as string) as boolean
    target = Analo_ProfileRules_find(existing, targetId)
    if target = invalid then return false
    if target.role = "Administrator" and Analo_ProfileRules_adminCount(existing) <= 1 then return false
    return true
end function

' A rename keeps the name non empty and unique ignoring case (the profile itself does not conflict with itself).
function Analo_ProfileRules_canRename(existing as object, targetId as string, name as string) as boolean
    if Analo_ProfileRules_find(existing, targetId) = invalid then return false
    n = Analo_ProfileRules_normalizeName(name)
    if n = "" then return false
    return not Analo_ProfileRules_nameTaken(existing, n, targetId)
end function

function Analo_ProfileRules_isRole(role as dynamic) as boolean
    if not Analo_Type_isString(role) then return false
    return role = "Administrator" or role = "Standard" or role = "Child" or role = "Guest"
end function

' Demoting the last administrator is refused, for the same reason as deleting it.
function Analo_ProfileRules_canChangeRole(existing as object, targetId as string, newRole as string) as boolean
    target = Analo_ProfileRules_find(existing, targetId)
    if target = invalid or not Analo_ProfileRules_isRole(newRole) then return false
    if target.role = "Administrator" and newRole <> "Administrator" and Analo_ProfileRules_adminCount(existing) <= 1 then return false
    return true
end function
