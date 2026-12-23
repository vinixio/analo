sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    c = t.colors
    m.index = 4
    m.keyNodes = []
    m.flow = invalid
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    bg.color = c.background
    place("title", c.textPrimary, 90)
    place("mask", c.textPrimary, 230)
    place("count", c.textMuted, 310)
    place("message", c.error, 370)
    place("note", c.textMuted, 960)
    m.top.findNode("message").height = 100
    m.top.findNode("title").height = 130
    m.top.findNode("note").height = 60
    m.timer = m.top.findNode("timer")
    m.timer.observeField("fire", "onTick")
    buildKeys()
end sub

sub place(id as String, color as String, y as Integer)
    n = m.top.findNode(id)
    n.width = m.tokens.safe.width
    n.translation = [m.tokens.safe.x, y]
    n.color = color
end sub

sub buildKeys()
    keys = m.top.findNode("keys")
    labels = Analo_Numpad_keys()
    w = 200
    gap = 24
    left = (m.tokens.screen.width - (3 * w + 2 * gap)) / 2
    for i = 0 to labels.Count() - 1
        b = createObject("roSGNode", "AnaloButton")
        b.minWidth = w
        b.translation = [left + (i mod 3) * (w + gap), 420 + Int(i / 3) * 112]
        b.id = "key" + Str(i).Trim()
        text = labels[i]
        if text = "delete" then text = AnaloUi_tr("pin_key_delete")
        if text = "ok" then text = AnaloUi_tr("pin_key_ok")
        b.text = text
        b.observeField("activated", "onKey")
        keys.appendChild(b)
        m.keyNodes.Push(b)
    end for
end sub

sub beginFlow()
    m.security = Analo_Profiles_services(m.global).security
    m.flow = Analo_PinFlow_create(m.top.mode, m.security)
    m.index = 4
    m.timer.control = "start"
    refresh()
    focusKey()
end sub

sub focusKey()
    if m.keyNodes.Count() > m.index then m.keyNodes[m.index].setFocus(true)
end sub

sub onKey(event as Object)
    if m.flow = invalid then return
    labels = Analo_Numpad_keys()
    ' Which key fired: the one that is focused.
    k = labels[m.index]
    if k = "delete"
        m.flow.backspace()
    else if k = "ok"
        if not m.flow.locked() then m.flow.submit()
    else
        m.flow.digit(k)
    end if
    refresh()
    if m.flow.done
        m.timer.control = "stop"
        m.flow.wipe()
        m.top.completed = true
    end if
end sub

sub onTick()
    if m.flow <> invalid then refresh()
end sub

sub refresh()
    v = m.flow.view()
    m.top.findNode("title").text = AnaloUi_tr(v.titleKey)
    m.top.findNode("mask").text = Analo_Pin_mask(v.entered)
    m.top.entered = v.entered
    if v.entered > 0
        m.top.findNode("count").text = Analo_Profiles_format(AnaloUi_tr("pin_entered_count"), v.entered)
    else
        m.top.findNode("count").text = " "
    end if
    msg = ""
    if v.step = "current" and v.lockSeconds > 0
        msg = Analo_Profiles_format(AnaloUi_tr("pin_error_locked"), v.lockSeconds)
    else if v.message <> ""
        msg = Analo_Profiles_format(AnaloUi_tr(v.message), v.messageArg)
    end if
    m.top.findNode("message").text = msg
    note = ""
    if m.top.mode = "create" or v.step = "new" or v.step = "confirm" then note = AnaloUi_tr("roku_pin_household_note")
    m.top.findNode("note").text = note
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "back"
        if m.flow <> invalid then m.flow.cancel()
        m.timer.control = "stop"
        m.top.cancelled = true
        return true
    end if
    if key = "up" or key = "down" or key = "left" or key = "right"
        m.index = Analo_Numpad_move(m.index, key)
        focusKey()
        return true
    end if
    return false
end function
