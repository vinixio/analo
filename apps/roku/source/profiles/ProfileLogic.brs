' ANALO profiles: pure logic behind the screens (stream S7a). No SceneGraph, no registry, no clock of its own.

' ---- text ------------------------------------------------------------------------------------------------

' Android format strings use "%1$d" (and "%1$s"); this substitutes the first argument.
function Analo_Profiles_format(template as string, arg as dynamic) as string
    text = ""
    if arg <> invalid then text = Analo_Profiles_str(arg)
    return template.Replace("%1$d", text).Replace("%1$s", text)
end function

function Analo_Profiles_str(v as dynamic) as string
    if Analo_Type_isString(v) then return v
    if Analo_Type_isNumber(v) then return Str(v).Trim()
    return ""
end function

' Whole seconds to show for a lockout, rounded up so "0 seconds" is never shown while still locked.
function Analo_Profiles_lockSeconds(remainingMs as longinteger) as integer
    if remainingMs <= 0 then return 0
    return Int((remainingMs + 999&) / 1000&)
end function

' ---- D-pad navigation on a grid ----------------------------------------------------------------------------

' New index after pressing key ("up","down","left","right") on a grid of count items in cols columns, row-major.
' Stays put at an edge and never lands on a missing cell (the last row can be short).
function Analo_Grid_move(index as integer, key as string, count as integer, cols as integer) as integer
    if count <= 0 then return 0
    target = index
    if key = "left"
        if index mod cols > 0 then target = index - 1
    else if key = "right"
        if index mod cols < cols - 1 then target = index + 1
    else if key = "up"
        target = index - cols
    else if key = "down"
        target = index + cols
    end if
    if target < 0 or target >= count then
        if key = "down" and index \ cols < (count - 1) \ cols then return count - 1
        return index
    end if
    return target
end function

' ---- profile picker ----------------------------------------------------------------------------------------

' Tiles: { kind: "profile", profile } for each profile, then { kind: "add" } when managing and there is room.
function Analo_Picker_tiles(profiles as object, managing as boolean) as object
    tiles = []
    for each p in profiles
        tiles.Push({ kind: "profile", profile: p })
    end for
    if managing and profiles.Count() < Analo_ProfileRules_maxProfiles() then tiles.Push({ kind: "add" })
    return tiles
end function

' Index of the profile to focus first: the active one, else the first.
function Analo_Picker_initialIndex(profiles as object, activeId as string) as integer
    for i = 0 to profiles.Count() - 1
        if profiles[i].id = activeId then return i
    end for
    return 0
end function

' Whether the startup picker is shown. Android shows it at every start (MainActivity startupGate); this stays
' a function so the root scene can decide from the profile count if the owner changes that.
function Analo_Picker_showAtStartup(profiles as object) as boolean
    return profiles.Count() > 0
end function

' ---- on-screen numeric pad ---------------------------------------------------------------------------------

' Keys, row-major, 3 columns: 1 2 3 / 4 5 6 / 7 8 9 / delete 0 ok.
function Analo_Numpad_keys() as object
    return ["1", "2", "3", "4", "5", "6", "7", "8", "9", "delete", "0", "ok"]
end function

function Analo_Numpad_move(index as integer, key as string) as integer
    return Analo_Grid_move(index, key, 12, 3)
end function

' Digits shown masked: one bullet per digit, never the digits (U+2022).
function Analo_Pin_mask(count as integer) as string
    s = ""
    for i = 1 to count
        s = s + Chr(8226)
        if i < count then s = s + " "
    end for
    return s
end function

' ---- PIN entry state machine --------------------------------------------------------------------------------
' mode: "verify" (administrator gate), "create" (no PIN yet) or "change" (verify the current PIN, then choose a new one).
' The digits live only in this object's buffer and are cleared on every step change and on completion. State is read by the
' component through view() (count and message ids only), so the digits never reach a node field.

function Analo_PinFlow_create(mode as string, security as object) as object
    flow = { mode: mode, security: security, buffer: "", first: "", step: "current", message: "", messageArg: invalid, done: false, cancelled: false }
    if mode = "create" then flow.step = "new"
    flow.digit = sub(d as string)
        if m.done or Len(m.buffer) >= PinPolicy_maxLength() then return
        m.buffer = m.buffer + d
        m.message = ""
        m.messageArg = invalid
    end sub
    flow.backspace = sub()
        if Len(m.buffer) > 0 then m.buffer = Left(m.buffer, Len(m.buffer) - 1)
    end sub
    flow.cancel = sub()
        m.wipe()
        m.cancelled = true
    end sub
    flow.wipe = sub()
        m.buffer = ""
        m.first = ""
    end sub
    flow.locked = function() as boolean
        return m.step = "current" and m.security.lockRemainingMs() > 0
    end function
    ' Title key for the current step (Android key names).
    flow.titleKey = function() as string
        if m.step = "current" then return "pin_title_verify"
        if m.step = "new" then return "pin_title_new"
        return "pin_title_confirm"
    end function
    ' Pressing OK on the pad. Returns nothing; read view() and done.
    flow.submit = sub()
        if m.done then return
        pin = m.buffer
        m.buffer = ""
        m.message = ""
        m.messageArg = invalid
        if m.step = "current"
            r = m.security.verify(pin)
            if r.result = "Success" or r.result = "NotSet"
                if m.mode = "change"
                    m.step = "new"
                else
                    m.done = true
                end if
            else if r.result = "Locked"
                m.message = "pin_error_locked"
                m.messageArg = Analo_Profiles_lockSeconds(r.remainingMs)
            else
                m.message = "pin_error_wrong"
                m.messageArg = r.attemptsBeforeLock
            end if
        else if m.step = "new"
            if PinPolicy_isValidFormat(pin)
                m.first = pin
                m.step = "confirm"
            else
                m.message = "pin_error_format"
            end if
        else
            first = m.first
            m.first = ""
            if first <> pin
                m.message = "pin_error_mismatch"
                m.step = "new"
            else if m.security.setPin(pin)
                m.done = true
            else
                m.message = "pin_error_format"
                m.step = "new"
            end if
        end if
    end sub
    ' What the component may show: no digits.
    flow.view = function() as object
        seconds = 0
        if m.step = "current" then seconds = Analo_Profiles_lockSeconds(m.security.lockRemainingMs())
        return { step: m.step, titleKey: m.titleKey(), entered: Len(m.buffer), message: m.message, messageArg: m.messageArg, lockSeconds: seconds, done: m.done }
    end function
    return flow
end function

' ---- profile management ------------------------------------------------------------------------------------
' ports.store: the AnaloStore_open result (profiles.list/save/remove); ports.newId() returns a unique id valid for the store.
' Every method returns { ok, reason } with reason one of: name, limit, notFound, lastAdmin, active, role, store.
' The PIN gate is the caller's job (AdminGate); the manager only enforces the profile rules.

function Analo_ProfileManager_create(ports as object) as object
    manager = { ports: ports }
    manager.list = function() as object
        return m.ports.store.profiles.list()
    end function
    manager.result = function(r as object) as object
        if r.ok then return { ok: true, reason: "" }
        return { ok: false, reason: "store" }
    end function
    manager.add = function(rawName as string, role as string, avatar as dynamic, startScreen as string) as object
        existing = m.list()
        if existing.Count() >= Analo_ProfileRules_maxProfiles() then return { ok: false, reason: "limit" }
        if not Analo_ProfileRules_canCreate(existing, rawName) then return { ok: false, reason: "name" }
        if not Analo_ProfileRules_isRole(role) then return { ok: false, reason: "role" }
        p = { id: m.ports.newId(), name: Analo_ProfileRules_normalizeName(rawName), role: role, avatar: Analo_ProfileRules_normalizeAvatar(avatar), startScreen: startScreen }
        r = m.result(m.ports.store.profiles.save(p))
        if r.ok then r.profile = p
        return r
    end function
    manager.update = function(id as string, changes as object) as object
        existing = m.list()
        target = Analo_ProfileRules_find(existing, id)
        if target = invalid then return { ok: false, reason: "notFound" }
        p = { id: target.id, name: target.name, role: target.role, avatar: target.avatar, startScreen: target.startScreen }
        if changes.name <> invalid
            if not Analo_ProfileRules_canRename(existing, id, changes.name) then return { ok: false, reason: "name" }
            p.name = Analo_ProfileRules_normalizeName(changes.name)
        end if
        if changes.role <> invalid
            if not Analo_ProfileRules_canChangeRole(existing, id, changes.role) then
                if Analo_ProfileRules_isRole(changes.role) then return { ok: false, reason: "lastAdmin" }
                return { ok: false, reason: "role" }
            end if
            p.role = changes.role
        end if
        if changes.avatar <> invalid then p.avatar = Analo_ProfileRules_normalizeAvatar(changes.avatar)
        if changes.startScreen <> invalid then p.startScreen = changes.startScreen
        r = m.result(m.ports.store.profiles.save(p))
        if r.ok then r.profile = p
        return r
    end function
    ' activeId: the profile in use cannot be removed (Android hides Remove for it).
    manager.remove = function(id as string, activeId as string) as object
        existing = m.list()
        if Analo_ProfileRules_find(existing, id) = invalid then return { ok: false, reason: "notFound" }
        if id = activeId then return { ok: false, reason: "active" }
        if not Analo_ProfileRules_canDelete(existing, id) then return { ok: false, reason: "lastAdmin" }
        return m.result(m.ports.store.profiles.remove(id))
    end function
    ' Whether to offer Remove for a profile.
    manager.canRemove = function(id as string, activeId as string) as boolean
        return id <> activeId and Analo_ProfileRules_canDelete(m.list(), id)
    end function
    return manager
end function

' Id for a new profile: 32 hex characters (valid for AnaloStore_validProfileId), from the platform UUID generator.
function Analo_ProfileManager_newId() as string
    return LCase(CreateObject("roDeviceInfo").GetRandomUUID().Replace("-", ""))
end function

' ---- avatars ---------------------------------------------------------------------------------------------
' Placeholder avatars: a flat color and the profile's initial, until the original avatar art exists (Android draws
' vector avatars in ui/Avatar.kt). Colors are muted hues that keep the Ivory initial readable.
function Analo_Avatar_color(index as integer) as string
    colors = ["0x4A6FA5FF", "0x6B8F71FF", "0x9C6B5AFF", "0x8A6FA5FF", "0xA58A4AFF", "0x4A8F9CFF", "0xA5566FFF", "0x667085FF"]
    return colors[Analo_ProfileRules_normalizeAvatar(index)]
end function

function Analo_Avatar_initial(name as string) as string
    if name = "" then return "?"
    return UCase(Left(name, 1))
end function

' Android role label key for a role name.
function Analo_Profiles_roleKey(role as string) as string
    return "role_" + LCase(role)
end function

function Analo_Profiles_startKey(screen as string) as string
    return "start_" + LCase(screen)
end function
