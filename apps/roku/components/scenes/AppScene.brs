sub init()
    m.welcome = m.top.findNode("welcome")
    m.welcome.observeField("done", "onWelcomeDone")
    m.welcome.setFocus(true)
end sub

sub onWelcomeDone()
    ' No next screen exists yet: the welcome stays up. Later streams route from welcomeDone.
    m.top.welcomeDone = true
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    ' Nothing is handled yet. BACK exits the app (ADR 013 adds the confirmation dialog in Phase 3).
    return false
end function
