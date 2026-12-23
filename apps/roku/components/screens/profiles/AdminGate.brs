sub init()
    m.pad = m.top.findNode("pad")
    m.pad.observeField("completed", "onCompleted")
    m.pad.observeField("cancelled", "onCancelled")
    m.action = ""
end sub

sub onRequest()
    security = Analo_Profiles_services(m.global).security
    m.action = m.top.request
    if not security.requiresPin()
        security.touch()
        m.top.adminUnlocked = m.action
        return
    end if
    m.pad.visible = true
    m.pad.setFocus(true)
    m.pad.mode = "verify"
    m.pad.begin = true
end sub

sub onCompleted()
    m.pad.visible = false
    m.top.adminUnlocked = m.action
end sub

sub onCancelled()
    m.pad.visible = false
    m.top.cancelled = true
end sub
