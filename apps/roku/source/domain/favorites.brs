' ANALO domain: favorites.
'
' Mirrors core/domain Favorites (docs/MULTIPLATFORM.md section 4). A profile's favorites are an ordered array of
' content id strings, newest first, at most 500. A favorite is only a preference: it never grants access, so every
' read goes through Analo_Authorization. All functions return new values and never modify their input.
'
' Per-profile isolation: callers keep one list per profile id. Analo_Favorites_toggleFor updates exactly one profile's
' list inside such a map and leaves the others untouched. Persistence is out of scope here.

function Analo_Favorites_max() as integer
    return 500
end function

function Analo_Favorites_contains(ids as dynamic, contentId as string) as boolean
    if not Analo_Type_isArray(ids) then return false
    for each id in ids
        if id = contentId then return true
    end for
    return false
end function

' Adds the id as the newest favorite, or removes it when present. Bounded by Analo_Favorites_max().
function Analo_Favorites_toggle(ids as dynamic, contentId as string) as object
    result = []
    if Analo_Favorites_contains(ids, contentId) then
        for each id in ids
            if id <> contentId then result.push(id)
        end for
        return result
    end if
    result.push(contentId)
    if Analo_Type_isArray(ids) then
        for each id in ids
            if result.count() >= Analo_Favorites_max() then exit for
            result.push(id)
        end for
    end if
    return result
end function

' byProfile is { "<profileId>": [ids] } (case-sensitive keys are the caller's concern, see Analo_Set_fromArray).
' Returns a copy of the map in which only the given profile's list changed.
function Analo_Favorites_toggleFor(byProfile as dynamic, profileId as string, contentId as string) as object
    result = CreateObject("roAssociativeArray")
    result.setModeCaseSensitive()
    if Analo_Type_isMap(byProfile) then result.append(byProfile)
    current = invalid
    if result.doesExist(profileId) then current = result[profileId]
    result[profileId] = Analo_Favorites_toggle(current, contentId)
    return result
end function

' The candidates (associative arrays with an id) that are favorites AND authorized, newest favorite first,
' without duplicates.
function Analo_Favorites_select(ids as dynamic, profile as dynamic, policy as dynamic, candidates as dynamic) as object
    result = []
    if not Analo_Type_isArray(ids) or not Analo_Type_isArray(candidates) then return result
    compiled = Analo_Authorization_compile(profile, policy)
    byId = CreateObject("roAssociativeArray")
    byId.setModeCaseSensitive()
    for each candidate in candidates
        if Analo_Type_isMap(candidate) and Analo_Type_isString(candidate.id) then
            if not byId.doesExist(candidate.id) then byId[candidate.id] = candidate
        end if
    end for
    for each id in ids
        if byId.doesExist(id) and Analo_Authorization_canAccessCompiled(compiled, id) then result.push(byId[id])
    end for
    return result
end function

' The virtual live "Favorites" category, or invalid when it would be empty (it then does not exist at all).
' Channels keep catalog order and duplicates across categories collapse.
function Analo_Favorites_channelCategory(ids as dynamic, profile as dynamic, policy as dynamic, categories as dynamic) as dynamic
    if not Analo_Type_isArray(ids) or not Analo_Type_isArray(categories) then return invalid
    compiled = Analo_Authorization_compile(profile, policy)
    favorites = Analo_Set_fromArray(ids)
    seen = CreateObject("roAssociativeArray")
    seen.setModeCaseSensitive()
    channels = []
    for each category in categories
        if Analo_Type_isMap(category) and Analo_Type_isArray(category.channels) then
            for each channel in category.channels
                if Analo_Type_isMap(channel) and Analo_Type_isString(channel.id) then
                    if favorites.doesExist(channel.id) and Analo_Authorization_canAccessCompiled(compiled, channel.id) and not seen.doesExist(channel.id) then
                        seen[channel.id] = true
                        channels.push(channel)
                    end if
                end if
            end for
        end if
    end for
    if channels.count() = 0 then return invalid
    ' The name is a placeholder: the UI shows the localized label for this category id.
    return { id: Analo_Favorites_categoryId(), name: "Favorites", channels: channels }
end function

function Analo_Favorites_categoryId() as string
    return "analo:favorites"
end function
