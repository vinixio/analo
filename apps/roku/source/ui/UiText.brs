' Component-side helpers (they use SceneGraph, so they are not part of the host test suite).

' tr(key): the localized string for key. The table is loaded once, on first use, into m.global.analoStrings
' (children are initialized before their parent scene, so the scene cannot load it first). The device locale
' picks en_US or es_ES. Named AnaloUi_tr because tr() is a Roku built-in with different semantics.
function AnaloUi_tr(key as String) as String
    g = m.global
    if g = invalid then return key
    if not g.hasField("analoStrings")
        locale = AnaloLocale_pick(CreateObject("roDeviceInfo").GetCurrentLocale())
        g.addFields({ analoStrings: AnaloLocale_load(locale) })
    end if
    return AnaloLocale_tr(g.analoStrings, key)
end function
