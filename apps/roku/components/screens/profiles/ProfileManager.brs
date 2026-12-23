sub init()
    m.tokens = AnaloUi_tokens()
    t = m.tokens
    bg = m.top.findNode("background")
    bg.width = t.screen.width
    bg.height = t.screen.height
    bg.color = t.colors.background
    m.title = m.top.findNode("title")
    m.title.width = t.safe.width
    m.title.translation = [t.safe.x, t.safe.y + 24]
    m.title.color = t.colors.textPrimary
    m.message = m.top.findNode("message")
    m.message.width = t.safe.width
    m.message.height = 60
    m.message.translation = [t.safe.x, 150]
    m.message.color = t.colors.error
    m.menuGroup = m.top.findNode("menu")
    m.keyboard = m.top.findNode("keyboard")
    m.keyboard.translation = [560, 330]
    m.pad = m.top.findNode("pad")
    m.pad.observeField("completed", "onGateDone")
    m.pad.observeField("cancelled", "onGateCancelled")
    m.buttons = []
    m.items = []
    m.focusIndex = 0
    m.panel = "list"
    m.targetId = ""
    m.draft = { name: "", role: "Standard", avatar: 0 }
    m.nameFor = "create"
end sub

sub beginFlow()
    m.services = Analo_Profiles_services(m.global)
    if m.services.security.requiresPin()
        m.pad.visible = true
        m.pad.setFocus(true)
        m.pad.mode = "verify"
        m.pad.begin = true
        return
    end if
    openList()
end sub

sub onGateDone()
    m.pad.visible = false
    openList()
end sub

sub onGateCancelled()
    m.pad.visible = false
    m.top.closed = true
end sub

function pm() as Object
    return m.services.manager
end function

' ---- panels ----------------------------------------------------------------------------------------------

sub openList()
    m.panel = "list"
    items = []
    for each p in pm().list()
        label = p.name + "  " + Chr(183) + "  " + AnaloUi_tr(Analo_Profiles_roleKey(p.role))
        if p.id = m.top.activeId then label = label + "  " + Chr(183) + "  " + AnaloUi_tr("roku_profiles_active")
        items.Push({ id: "edit:" + p.id, text: label })
    end for
    if pm().list().Count() < Analo_ProfileRules_maxProfiles() then items.Push({ id: "add", text: AnaloUi_tr("profiles_add") })
    items.Push({ id: "done", text: AnaloUi_tr("profiles_done") })
    show(AnaloUi_tr("profiles_manage_title"), items, 0)
end sub

sub openEdit(id as String)
    m.panel = "edit"
    m.targetId = id
    p = Analo_ProfileRules_find(pm().list(), id)
    if p = invalid
        openList()
        return
    end if
    items = [
        { id: "rename", text: AnaloUi_tr("roku_profiles_rename") }
        { id: "role", text: AnaloUi_tr("roku_profiles_role_heading") + ": " + AnaloUi_tr(Analo_Profiles_roleKey(p.role)) }
        { id: "avatar", text: AnaloUi_tr("profiles_choose_avatar") }
        { id: "start", text: AnaloUi_tr("profiles_start_heading") }
    ]
    if pm().canRemove(id, m.top.activeId) then items.Push({ id: "remove", text: AnaloUi_tr("profiles_remove") })
    items.Push({ id: "back", text: AnaloUi_tr("action_back") })
    show(p.name, items, 0)
    if Analo_ProfileRules_adminCount(pm().list()) <= 1 and p.role = "Administrator" then m.message.text = AnaloUi_tr("roku_profiles_last_admin")
end sub

sub openChoice(kind as String)
    m.panel = kind
    items = []
    current = invalid
    if m.nameFor = "edit" then current = Analo_ProfileRules_find(pm().list(), m.targetId)
    if kind = "role"
        for each r in ["Administrator", "Standard", "Child", "Guest"]
            items.Push({ id: "set:" + r, text: AnaloUi_tr(Analo_Profiles_roleKey(r)), active: current <> invalid and current.role = r })
        end for
        heading = AnaloUi_tr("roku_profiles_role_heading")
    else if kind = "avatar"
        for i = 0 to Analo_ProfileRules_avatarCount() - 1
            items.Push({ id: "set:" + Str(i).Trim(), text: Analo_Profiles_format(AnaloUi_tr("profiles_avatar_n"), i + 1), active: current <> invalid and current.avatar = i })
        end for
        heading = AnaloUi_tr("profiles_choose_avatar")
    else
        for each s in ["Live", "Movies", "Series"]
            items.Push({ id: "set:" + s, text: AnaloUi_tr(Analo_Profiles_startKey(s)), active: current <> invalid and current.startScreen = s })
        end for
        heading = AnaloUi_tr("profiles_start_heading")
    end if
    items.Push({ id: "back", text: AnaloUi_tr("action_cancel") })
    show(heading, items, 0)
end sub

sub openName(forWhat as String, initial as String)
    m.panel = "name"
    m.nameFor = forWhat
    m.items = [{ id: "save", text: AnaloUi_tr("roku_profiles_save") }, { id: "back", text: AnaloUi_tr("action_cancel") }]
    show(AnaloUi_tr("profiles_name_field"), m.items, 0)
    m.keyboard.visible = true
    m.keyboard.text = initial
    m.keyboard.setFocus(true)
end sub

sub openConfirm()
    m.panel = "confirm"
    show(AnaloUi_tr("profiles_remove_confirm"), [{ id: "remove!", text: AnaloUi_tr("profiles_remove") }, { id: "back", text: AnaloUi_tr("action_cancel") }], 1)
end sub

' Draws a vertical menu of AnaloButtons and focuses one.
sub show(heading as String, items as Object, focus as Integer)
    m.title.text = heading
    m.message.text = " "
    m.keyboard.visible = false
    while m.menuGroup.getChildCount() > 0
        m.menuGroup.removeChildIndex(0)
    end while
    m.buttons = []
    m.items = items
    y = 240
    if m.panel = "name" then y = 190
    for i = 0 to items.Count() - 1
        b = createObject("roSGNode", "AnaloButton")
        b.minWidth = 720
        b.text = items[i].text
        b.active = items[i].active = true
        b.translation = [600, y + i * 104]
        if m.panel = "name" then b.translation = [600 + i * 760 - 380, y]
        b.observeField("activated", "onPress")
        m.menuGroup.appendChild(b)
        m.buttons.Push(b)
    end for
    m.focusIndex = focus
    if m.panel <> "name" then m.buttons[focus].setFocus(true)
end sub

sub onPress()
    if m.services = invalid then return
    m.services.security.touch()
    if m.panel = "name" and m.keyboard.hasFocus() then return
    id = m.items[m.focusIndex].id
    if id = "done"
        m.top.closed = true
    else if id = "add"
        m.nameFor = "create"
        m.draft = { name: "", role: "Standard", avatar: 0 }
        openName("create", "")
    else if Left(id, 5) = "edit:"
        m.nameFor = "edit"
        openEdit(Mid(id, 6))
    else if id = "rename"
        openName("edit", Analo_ProfileRules_find(pm().list(), m.targetId).name)
    else if id = "role" or id = "avatar" or id = "start"
        m.nameFor = "edit"
        openChoice(id)
    else if id = "remove"
        openConfirm()
    else if id = "remove!"
        r = pm().remove(m.targetId, m.top.activeId)
        finish(r, "list")
    else if id = "save"
        saveName()
    else if Left(id, 4) = "set:"
        applyChoice(Mid(id, 5))
    else if id = "back"
        goBack()
    end if
end sub

sub saveName()
    text = m.keyboard.text
    if m.nameFor = "create"
        m.draft.name = text
        if not Analo_ProfileRules_canCreate(pm().list(), text)
            m.message.text = AnaloUi_tr("profiles_name_rejected")
            return
        end if
        m.keyboard.visible = false
        m.panel = "create-role"
        openChoice("role")
        m.panel = "role"
    else
        r = pm().update(m.targetId, { name: text })
        finish(r, "edit")
    end if
end sub

sub applyChoice(value as String)
    if m.nameFor = "create"
        if m.panel = "role"
            m.draft.role = value
            openChoice("avatar")
        else
            m.draft.avatar = value.ToInt()
            r = pm().add(m.draft.name, m.draft.role, m.draft.avatar, "Live")
            m.draft = { name: "", role: "Standard", avatar: 0 }
            finish(r, "list")
        end if
        return
    end if
    changes = {}
    if m.panel = "role" then changes.role = value
    if m.panel = "avatar" then changes.avatar = value.ToInt()
    if m.panel = "start" then changes.startScreen = value
    finish(pm().update(m.targetId, changes), "edit")
end sub

sub finish(r as Object, after as String)
    if r.ok
        m.top.profilesChanged = true
        if after = "list" then openList() else openEdit(m.targetId)
        return
    end if
    msg = AnaloUi_tr("roku_profiles_error")
    if r.reason = "name" then msg = AnaloUi_tr("profiles_name_rejected")
    if r.reason = "lastAdmin" then msg = AnaloUi_tr("roku_profiles_last_admin")
    if after = "list" then openList() else openEdit(m.targetId)
    m.message.text = msg
end sub

sub goBack()
    if m.panel = "list"
        m.top.closed = true
    else if m.panel = "edit"
        openList()
    else if m.nameFor = "create"
        openList()
    else if m.panel = "name" or m.panel = "role" or m.panel = "avatar" or m.panel = "start" or m.panel = "confirm"
        openEdit(m.targetId)
    end if
end sub

function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if key = "back"
        goBack()
        return true
    end if
    if m.panel = "name"
        ' Up from the keyboard goes to Save/Cancel, down returns.
        if key = "up" and m.keyboard.hasFocus()
            m.buttons[0].setFocus(true)
            m.focusIndex = 0
            return true
        else if key = "down" and not m.keyboard.hasFocus()
            m.keyboard.setFocus(true)
            return true
        else if (key = "left" or key = "right") and not m.keyboard.hasFocus()
            m.focusIndex = 1 - m.focusIndex
            m.buttons[m.focusIndex].setFocus(true)
            return true
        end if
        return false
    end if
    if key = "down" and m.focusIndex < m.buttons.Count() - 1
        m.focusIndex = m.focusIndex + 1
    else if key = "up" and m.focusIndex > 0
        m.focusIndex = m.focusIndex - 1
    else
        return false
    end if
    m.buttons[m.focusIndex].setFocus(true)
    return true
end function
