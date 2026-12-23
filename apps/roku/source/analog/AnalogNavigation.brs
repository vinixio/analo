' ANALO analog navigation: pure logic, no SceneGraph, no registry, no network.
'
' Re-implementation of core/domain AnalogNavigation.kt (AnalogState, AnalogAction) and ChannelNumberEntry.kt
' (NumberEntry). Android is the source of truth; tests/live replicates AnalogNavigationTest.kt and
' ChannelNumberTest.kt. Functions are prefixed AnaloAnalog_ because brs-node has no namespaces.
'
' Data model (plain associative arrays and arrays):
'   category: { id: string, name: string, channels: [channel] }     already ordered and already filtered for the
'   channel:  { id: string, number: integer or invalid, name: string, logo: string or invalid, epgId: string or invalid }
'   state:    { categories, categoryId, channelId, lastByCategory: { categoryId: channelId }, wraparound: boolean,
'               previousChannelId }
'
' The state is never mutated: every function returns a new state, or the same object when nothing changed (compare
' with AnaloAnalog_equal, which mirrors Kotlin data-class equality). The categories passed in must already be
' authorized for the active profile; this module never grants access.

' ---------------------------------------------------------------------------------------------------------------------
' Constants and actions.
' ---------------------------------------------------------------------------------------------------------------------
function AnaloAnalog_action() as object
    return { PreviousChannel: "PreviousChannel", NextChannel: "NextChannel", PreviousCategory: "PreviousCategory", NextCategory: "NextCategory" }
end function

' Same value as Favorites.FAVORITES_CATEGORY and Analo_Favorites_categoryId().
function AnaloAnalog_favoritesId() as string
    return "analo:favorites"
end function

function AnaloAnalog_maxDigits() as integer
    return 5
end function

' ---------------------------------------------------------------------------------------------------------------------
' Construction and equality.
' ---------------------------------------------------------------------------------------------------------------------
function AnaloAnalog_newMap() as object
    map = {}
    map.setModeCaseSensitive()
    return map
end function

function AnaloAnalog_cloneMap(source as dynamic) as object
    map = AnaloAnalog_newMap()
    if type(source) = "roAssociativeArray" then
        for each pair in source.items()
            map[pair.key] = pair.value
        end for
    end if
    return map
end function

function AnaloAnalog_make(categories as object, categoryId as dynamic, channelId as dynamic, lastByCategory as dynamic, wraparound as boolean, previousChannelId as dynamic) as object
    return {
        categories: categories
        categoryId: categoryId
        channelId: channelId
        lastByCategory: AnaloAnalog_cloneMap(lastByCategory)
        wraparound: wraparound
        previousChannelId: previousChannelId
    }
end function

function AnaloAnalog_copy(s as object) as object
    return AnaloAnalog_make(s.categories, s.categoryId, s.channelId, s.lastByCategory, s.wraparound, s.previousChannelId)
end function

' First valid selection for the given (already authorized) categories.
function AnaloAnalog_initial(categories as object, wraparound = true as boolean) as object
    return AnaloAnalog_normalized(AnaloAnalog_make(categories, invalid, invalid, invalid, wraparound, invalid))
end function

' Applies a remembered selection; invalid or unauthorized entries fall back through normalized().
function AnaloAnalog_restored(s as object, categoryId as dynamic, channelId as dynamic, lastByCategory as dynamic) as object
    return AnaloAnalog_normalized(AnaloAnalog_make(s.categories, categoryId, channelId, lastByCategory, s.wraparound, s.previousChannelId))
end function

' Structural equality of the selection (what a Kotlin data class would compare). Categories compare by identity.
function AnaloAnalog_equal(a as object, b as object) as boolean
    if a = invalid or b = invalid then return false
    if a.categoryId <> b.categoryId then return false
    if a.channelId <> b.channelId then return false
    if a.previousChannelId <> b.previousChannelId then return false
    if a.wraparound <> b.wraparound then return false
    if FormatJson(a.lastByCategory) <> FormatJson(b.lastByCategory) then return false
    return FormatJson(a.categories) = FormatJson(b.categories)
end function

' ---------------------------------------------------------------------------------------------------------------------
' Queries.
' ---------------------------------------------------------------------------------------------------------------------
' Categories that have at least one channel. Empty categories are skipped by every navigation.
function AnaloAnalog_eligible(s as object) as object
    list = []
    for each category in s.categories
        if category.channels.count() > 0 then list.push(category)
    end for
    return list
end function

function AnaloAnalog_currentCategory(s as object) as dynamic
    if s.categoryId = invalid then return invalid
    for each category in AnaloAnalog_eligible(s)
        if category.id = s.categoryId then return category
    end for
    return invalid
end function

function AnaloAnalog_currentChannel(s as object) as dynamic
    category = AnaloAnalog_currentCategory(s)
    if category = invalid or s.channelId = invalid then return invalid
    for each channel in category.channels
        if channel.id = s.channelId then return channel
    end for
    return invalid
end function

function AnaloAnalog_indexOfChannel(channels as object, id as dynamic) as integer
    if id = invalid then return -1
    for i = 0 to channels.count() - 1
        if channels[i].id = id then return i
    end for
    return -1
end function

' 1-based position of the current category among the navigable ones: { index, count }, or invalid.
function AnaloAnalog_categoryPosition(s as object) as dynamic
    list = AnaloAnalog_eligible(s)
    for i = 0 to list.count() - 1
        if list[i].id = s.categoryId then return { index: i + 1, count: list.count() }
    end for
    return invalid
end function

' ---------------------------------------------------------------------------------------------------------------------
' Navigation.
' ---------------------------------------------------------------------------------------------------------------------
function AnaloAnalog_reduce(s as object, action as string) as object
    a = AnaloAnalog_action()
    if action = a.NextChannel then return AnaloAnalog_moveChannel(s, 1)
    if action = a.PreviousChannel then return AnaloAnalog_moveChannel(s, -1)
    if action = a.NextCategory then return AnaloAnalog_moveCategory(s, 1)
    if action = a.PreviousCategory then return AnaloAnalog_moveCategory(s, -1)
    return s
end function

function AnaloAnalog_moveChannel(s as object, delta as integer) as object
    category = AnaloAnalog_currentCategory(s)
    if category = invalid
        n = AnaloAnalog_normalized(s)
        if AnaloAnalog_equal(n, s) then return s
        return n
    end if
    index = AnaloAnalog_indexOfChannel(category.channels, s.channelId)
    if index < 0 then index = 0
    target = AnaloAnalog_step(s, index, delta, category.channels.count())
    if target < 0 then return s
    return AnaloAnalog_select(s, category, category.channels[target].id)
end function

function AnaloAnalog_moveCategory(s as object, delta as integer) as object
    list = AnaloAnalog_eligible(s)
    if list.count() = 0 then return s
    index = 0
    for i = 0 to list.count() - 1
        if list[i].id = s.categoryId
            index = i
            exit for
        end if
    end for
    target = AnaloAnalog_step(s, index, delta, list.count())
    if target < 0 then return s
    category = list[target]
    channelId = category.channels[0].id
    remembered = s.lastByCategory[category.id]
    if remembered <> invalid and AnaloAnalog_indexOfChannel(category.channels, remembered) >= 0 then channelId = remembered
    return AnaloAnalog_select(s, category, channelId)
end function

' New index, or -1 when navigation must not move (single item or hard edge without wraparound).
function AnaloAnalog_step(s as object, index as integer, delta as integer, size as integer) as integer
    if size <= 1 then return -1
    raw = index + delta
    if raw >= 0 and raw < size then return raw
    if s.wraparound then return (raw + size) mod size
    return -1
end function

' Recomputes a valid selection, e.g. after the authorized catalog changed.
function AnaloAnalog_normalized(s as object) as object
    category = AnaloAnalog_currentCategory(s)
    if category = invalid
        list = AnaloAnalog_eligible(s)
        if list.count() = 0 then return AnaloAnalog_make(s.categories, invalid, invalid, s.lastByCategory, s.wraparound, s.previousChannelId)
        category = list[0]
    end if
    index = AnaloAnalog_indexOfChannel(category.channels, s.channelId)
    if index < 0
        index = AnaloAnalog_indexOfChannel(category.channels, s.lastByCategory[category.id])
    end if
    if index < 0 then index = 0
    return AnaloAnalog_select(s, category, category.channels[index].id)
end function

' Tunes to a channel if it is part of the authorized categories; otherwise nothing changes.
function AnaloAnalog_withChannel(s as object, channelId as dynamic) as object
    for each category in AnaloAnalog_eligible(s)
        if AnaloAnalog_indexOfChannel(category.channels, channelId) >= 0 then return AnaloAnalog_select(s, category, channelId)
    end for
    return s
end function

function AnaloAnalog_select(s as object, category as object, channelId as string) as object
    previous = s.previousChannelId
    if channelId <> s.channelId
        if s.channelId <> invalid then previous = s.channelId
    end if
    last = AnaloAnalog_cloneMap(s.lastByCategory)
    last[category.id] = channelId
    return AnaloAnalog_make(s.categories, category.id, channelId, last, s.wraparound, previous)
end function

' ---------------------------------------------------------------------------------------------------------------------
' Direct access by channel number.
' ---------------------------------------------------------------------------------------------------------------------
function AnaloAnalog_isInt(v as dynamic) as boolean
    t = type(v)
    return t = "Integer" or t = "roInt" or t = "roInteger" or t = "LongInteger"
end function

' Authorized channels that have a number: [{ category, channel }], home categories first so Favorites never hides
' the real category.
function AnaloAnalog_numbered(s as object) as object
    fav = AnaloAnalog_favoritesId()
    ordered = []
    list = AnaloAnalog_eligible(s)
    for each category in list
        if category.id <> fav then ordered.push(category)
    end for
    for each category in list
        if category.id = fav then ordered.push(category)
    end for
    out = []
    for each category in ordered
        for each channel in category.channels
            if AnaloAnalog_isInt(channel.number) then out.push({ category: category, channel: channel })
        end for
    end for
    return out
end function

' Every channel number the active profile can tune to, without duplicates.
function AnaloAnalog_channelNumbers(s as object) as object
    seen = {}
    out = []
    for each hit in AnaloAnalog_numbered(s)
        key = hit.channel.number.toStr()
        if not seen.doesExist(key)
            seen[key] = true
            out.push(hit.channel.number)
        end if
    end for
    return out
end function

' The match for a number: the current category wins when the number is repeated, then the first home category.
function AnaloAnalog_findNumber(s as object, number as integer) as dynamic
    first = invalid
    for each hit in AnaloAnalog_numbered(s)
        if hit.channel.number = number
            if hit.category.id = s.categoryId then return hit
            if first = invalid then first = hit
        end if
    end for
    return first
end function

function AnaloAnalog_channelByNumber(s as object, number as integer) as dynamic
    hit = AnaloAnalog_findNumber(s, number)
    if hit = invalid then return invalid
    return hit.channel
end function

' Tunes to the channel numbered `number`; invalid when no authorized channel has it.
function AnaloAnalog_withNumber(s as object, number as integer) as dynamic
    hit = AnaloAnalog_findNumber(s, number)
    if hit = invalid then return invalid
    return AnaloAnalog_select(s, hit.category, hit.channel.id)
end function

' Back to the channel watched before this one (the "recall" key); invalid when there is none or nothing would change.
function AnaloAnalog_withPreviousChannel(s as object) as dynamic
    if s.previousChannelId = invalid then return invalid
    n = AnaloAnalog_withChannel(s, s.previousChannelId)
    if AnaloAnalog_equal(n, s) then return invalid
    return n
end function

' ---------------------------------------------------------------------------------------------------------------------
' Number entry (typing with number keys, or dialing with the arrow keys). Mirrors NumberEntry.
'   { digits: string, dialing: boolean, notFound: boolean }
' ---------------------------------------------------------------------------------------------------------------------
function AnaloAnalog_entryNew() as object
    return { digits: "", dialing: false, notFound: false }
end function

function AnaloAnalog_entryDial() as object
    return { digits: "0", dialing: true, notFound: false }
end function

function AnaloAnalog_entryWith(digits as string, dialing as boolean, notFound as boolean) as object
    return { digits: digits, dialing: dialing, notFound: notFound }
end function

' The number entered so far, or invalid while empty or all zeros (leading zeros carry no meaning).
function AnaloAnalog_entryValue(e as object) as dynamic
    text = e.digits
    while Len(text) > 0 and Left(text, 1) = "0"
        text = Mid(text, 2)
    end while
    if text = "" then return invalid
    return Val(text)
end function

' A digit from the number keys. Starts afresh after a failed lookup; digits beyond the maximum are ignored.
function AnaloAnalog_entryTyped(e as object, digit as integer) as object
    base = e
    if e.notFound then base = AnaloAnalog_entryNew()
    if AnaloAnalog_entryValue(base) = invalid and digit = 0 then return AnaloAnalog_entryWith("", base.dialing, base.notFound)
    if Len(base.digits) >= AnaloAnalog_maxDigits() then return base
    return AnaloAnalog_entryWith(base.digits + digit.toStr(), base.dialing, base.notFound)
end function

' True when the value exists and no other channel number starts with these digits, so waiting would only slow things.
function AnaloAnalog_entryIsUnambiguous(e as object, numbers as object) as boolean
    v = AnaloAnalog_entryValue(e)
    if v = invalid then return false
    found = false
    for each n in numbers
        if n = v then found = true
    end for
    if not found then return false
    text = Str(v).trim()
    for each n in numbers
        if n <> v
            other = Str(n).trim()
            if Left(other, Len(text)) = text then return false
        end if
    end for
    return true
end function

' Dialing: UP/DOWN spin the last digit (wrapping 9 to 0).
function AnaloAnalog_entrySpin(e as object, delta as integer) as object
    if e.digits = "" then return AnaloAnalog_entryWith(Str(((delta mod 10) + 10) mod 10).trim(), e.dialing, e.notFound)
    last = Asc(Right(e.digits, 1)) - 48
    spun = (((last + delta) mod 10) + 10) mod 10
    return AnaloAnalog_entryWith(Left(e.digits, Len(e.digits) - 1) + Str(spun).trim(), e.dialing, e.notFound)
end function

function AnaloAnalog_entryMoreDigits(e as object) as object
    if Len(e.digits) >= AnaloAnalog_maxDigits() then return e
    return AnaloAnalog_entryWith(e.digits + "0", e.dialing, e.notFound)
end function

' Removes the last digit; invalid means nothing is left and the entry should close.
function AnaloAnalog_entryFewerDigits(e as object) as dynamic
    if Len(e.digits) <= 1 then return invalid
    return AnaloAnalog_entryWith(Left(e.digits, Len(e.digits) - 1), e.dialing, e.notFound)
end function
