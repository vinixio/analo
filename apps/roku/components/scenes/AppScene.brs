sub init()
    ' Placeholder scene for the scaffold: the real welcome screen arrives with Phase 1.
    m.top.setFocus(true)
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    ' Nothing is handled yet. BACK exits the app (ADR 013 adds the confirmation dialog in Phase 3).
    return false
end function
