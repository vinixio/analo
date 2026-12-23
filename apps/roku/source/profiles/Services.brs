' ANALO profiles: wiring of the real services (stream S7a).
'
' SceneGraph node fields cannot carry functions (brs-node strips them, and a device is not known to keep them), so
' components never receive a services object through a field. Each component builds its own from here, over the same
' Registry and the same global session holder. Only data crosses component boundaries (signals and plain fields).
'
' Returns { security, manager, store }. global is the component's m.global node.
function Analo_Profiles_services(global as object) as object
    adapter = AnaloStore_createRegistryAdapter()
    store = AnaloStore_open(adapter)
    session = { global: global }
    session.get = function() as longinteger
        if not m.global.hasField("analoAdminUntil") then return 0&
        return Analo_AdminSecurity_parseLong(m.global.analoAdminUntil)
    end function
    session.set = sub(ms as longinteger)
        if not m.global.hasField("analoAdminUntil") then m.global.addFields({ analoAdminUntil: "0" })
        m.global.analoAdminUntil = ms.ToStr()
    end sub
    security = Analo_AdminSecurity_create({
        storage: Analo_AdminSecurity_registryStorage(adapter)
        clock: Analo_AdminSecurity_wallClockMs
        session: session
    })
    manager = Analo_ProfileManager_create({ store: store, newId: Analo_ProfileManager_newId })
    return { security: security, manager: manager, store: store }
end function
