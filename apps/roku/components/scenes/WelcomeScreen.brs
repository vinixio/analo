sub init()
    t = AnaloUi_tokens()
    c = t.colors
    m.background = m.top.findNode("background")
    m.background.width = t.screen.width
    m.background.height = t.screen.height
    m.background.color = c.background

    ' LayoutGroup centers its children around its translation: the middle of the safe area.
    m.top.findNode("column").translation = [t.safe.x + t.safe.width / 2, t.safe.y + t.safe.height / 2]

    m.wordmark = m.top.findNode("wordmark")
    m.tagline = m.top.findNode("tagline")
    m.wordmark.color = c.textPrimary
    m.tagline.color = c.textSecondary
    m.wordmark.width = t.safe.width
    m.tagline.width = t.safe.width
    m.wordmark.text = AnaloUi_tr("brand_wordmark")
    m.tagline.text = AnaloUi_tr("splash_tagline")

    m.timer = m.top.findNode("timer")
    m.timer.duration = t.timing.splashSeconds
    m.timer.observeField("fire", "onTimer")
    if m.top.autoDismiss then m.timer.control = "start"
    m.top.setFocus(true)
end sub

sub onTimer()
    finish()
end sub

sub finish()
    if m.top.done then return
    m.timer.control = "stop"
    m.top.done = true
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    ' BACK is not handled here (ADR 013 comes later).
    if key = "back" then return false
    if press then finish()
    return true
end function

function handleKey(key as String) as Boolean
    return onKeyEvent(key, true)
end function
