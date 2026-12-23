' ANALO app navigation: one stack of screens with a predictable BACK. Pure BrightScript (no SceneGraph), host-tested.
'
' Rules (docs/ROKU.md section 5, ADR 013 option A):
'   * push(id) of a screen that is already on the stack returns to it and drops everything above (no duplicates);
'   * BACK pops one screen; with a single screen left it asks for the one "Exit ANALO?" confirmation;
'   * a screen that owns BACK itself (the analog live screen, ADR 013 A) is never popped by the host: it reports
'     exitRequested after its own dialog;
'   * HOME is never intercepted (the platform handles it).

function AppNav_new() as object
    return { stack: [] }
end function

function AppNav_count(nav as object) as integer
    return nav.stack.Count()
end function

function AppNav_top(nav as object) as dynamic
    if nav.stack.Count() = 0 then return invalid
    return nav.stack[nav.stack.Count() - 1]
end function

function AppNav_topId(nav as object) as string
    t = AppNav_top(nav)
    if t = invalid then return ""
    return t.id
end function

function AppNav_ids(nav as object) as object
    ids = []
    for each e in nav.stack
        ids.Push(e.id)
    end for
    return ids
end function

function AppNav_indexOf(nav as object, id as string) as integer
    for i = 0 to nav.stack.Count() - 1
        if nav.stack[i].id = id then return i
    end for
    return -1
end function

' Replaces the whole stack with one screen (profile switch, startup, after a source change).
sub AppNav_reset(nav as object, id as string, params = invalid as dynamic)
    nav.stack = [{ id: id, params: params }]
end sub

' Replaces the whole stack with several screens, the last one on top.
sub AppNav_resetTo(nav as object, ids as object)
    nav.stack = []
    for each id in ids
        nav.stack.Push({ id: id, params: invalid })
    end for
end sub

' Returns "pushed" or "revisited". A revisited screen drops the screens above it.
function AppNav_push(nav as object, id as string, params = invalid as dynamic) as string
    at = AppNav_indexOf(nav, id)
    if at >= 0 then
        while nav.stack.Count() > at + 1
            nav.stack.Pop()
        end while
        nav.stack[at].params = params
        return "revisited"
    end if
    nav.stack.Push({ id: id, params: params })
    return "pushed"
end function

' Replaces the top screen.
sub AppNav_replaceTop(nav as object, id as string, params = invalid as dynamic)
    if nav.stack.Count() > 0 then nav.stack.Pop()
    nav.stack.Push({ id: id, params: params })
end sub

function AppNav_pop(nav as object) as dynamic
    if nav.stack.Count() <= 1 then return invalid
    return nav.stack.Pop()
end function

' What BACK does for the host: "pop" or "exit" (open the single Exit confirmation).
function AppNav_back(nav as object) as string
    if nav.stack.Count() > 1 then return "pop"
    return "exit"
end function

' Screens that handle BACK themselves (the host does not pop them and does not show its own exit dialog for them).
function AppNav_ownsBack(id as string) as boolean
    return id = "live"
end function
