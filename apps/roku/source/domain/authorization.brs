' ANALO domain: central authorization (default-deny).
'
' Mirrors core/domain Authorization / ParentalPolicy (docs/MULTIPLATFORM.md section 4):
'   * deny wins over allow;
'   * restricted roles (Child, Guest) need an explicit allow;
'   * every other role sees everything that is not denied;
'   * categories left empty after filtering are dropped, so names and counts do not leak.
'
' Pure functions over plain associative arrays. No registry, no UI, no network.
'
' Data shapes:
'   profile  = { role: "Administrator" | "Standard" | "Guest" | "Child" }
'   policy   = { allowed: [ "<contentId>", ... ], denied: [ "<contentId>", ... ] }
'   category = { id: "<categoryId>", name: "<name>", channels: [ { id: "<contentId>", ... }, ... ] }
'
' Content ids are case-sensitive opaque strings, but roAssociativeArray keys are case-insensitive by default.
' Every lookup set in this domain therefore calls setModeCaseSensitive() (see Analo_Set_fromArray).

' True for the roles that default to deny. An unknown or missing role is treated as restricted: failing closed is
' the only safe answer for a parental-control decision (Android cannot produce such a role).
function Analo_Authorization_isRestricted(profile as dynamic) as boolean
    if not Analo_Type_isMap(profile) then return true
    role = profile.role
    if not Analo_Type_isString(role) then return true
    if role = "Administrator" or role = "Standard" then return false
    return true
end function

' True when the profile may see the content id.
function Analo_Authorization_canAccess(profile as dynamic, policy as dynamic, contentId as dynamic) as boolean
    compiled = Analo_Authorization_compile(profile, policy)
    return Analo_Authorization_canAccessCompiled(compiled, contentId)
end function

' Removes the channels the profile may not see, and the categories left empty.
' Returns a new array; the input is not modified.
function Analo_Authorization_filter(profile as dynamic, policy as dynamic, categories as dynamic) as object
    return Analo_Authorization_filterItems(profile, policy, categories, "channels")
end function

' Same rule for any list of items inside categories ("channels", "movies" or "series").
function Analo_Authorization_filterItems(profile as dynamic, policy as dynamic, categories as dynamic, itemsKey as string) as object
    result = []
    if not Analo_Type_isArray(categories) then return result
    compiled = Analo_Authorization_compile(profile, policy)
    for each category in categories
        if Analo_Type_isMap(category) then
            items = category[itemsKey]
            visible = []
            if Analo_Type_isArray(items) then
                for each item in items
                    if Analo_Type_isMap(item) and Analo_Authorization_canAccessCompiled(compiled, item.id) then visible.push(item)
                end for
            end if
            if visible.count() > 0 then
                copy = {}
                copy.append(category)
                copy[itemsKey] = visible
                result.push(copy)
            end if
        end if
    end for
    return result
end function

' Pre-computes the case-sensitive lookup sets once, so filtering a large catalog is linear.
function Analo_Authorization_compile(profile as dynamic, policy as dynamic) as object
    allowed = invalid
    denied = invalid
    if Analo_Type_isMap(policy) then
        allowed = policy.allowed
        denied = policy.denied
    end if
    return {
        restricted: Analo_Authorization_isRestricted(profile)
        allowed: Analo_Set_fromArray(allowed)
        denied: Analo_Set_fromArray(denied)
    }
end function

function Analo_Authorization_canAccessCompiled(compiled as object, contentId as dynamic) as boolean
    if not Analo_Type_isString(contentId) then return false
    if compiled.denied.doesExist(contentId) then return false
    if compiled.restricted then return compiled.allowed.doesExist(contentId)
    return true
end function

' Case-sensitive set of strings, as an associative array whose values are true.
function Analo_Set_fromArray(values as dynamic) as object
    set = CreateObject("roAssociativeArray")
    set.setModeCaseSensitive()
    if Analo_Type_isArray(values) then
        for each value in values
            if Analo_Type_isString(value) then set[value] = true
        end for
    end if
    return set
end function
