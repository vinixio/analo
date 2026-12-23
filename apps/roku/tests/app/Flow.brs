' Headless app-flow test (brs-node, DEMO build only). Drives AppScene with scripted key events and control activations and
' asserts the screen sequence. It proves the navigation, data flow and BACK rules on the interpreter. It does NOT prove
' rendering, focus, real playback, Tasks (CatalogRepository/HttpTask run only on a device) or anything on a real Roku.
'
' Conventions: press(k) = a remote key through AppScene.injectKey (screens with handleKey get the key itself; for the
' others the key bubbles to the host exactly as on a device). act(...) = "OK on a control" for screens whose buttons or
' grid are SceneGraph focus targets that brs-node cannot focus (their `activated`/`itemSelected` field is set instead).

sub AppTest_resetRegistry()
    reg = CreateObject("roRegistry")
    for each s in reg.GetSectionList()
        reg.Delete(s)
    end for
    reg.Flush()
end sub

function AppTest_press(scene as object, key as string) as boolean
    return scene.callFunc("injectKey", key)
end function

function AppTest_node(scene as object, id as string) as dynamic
    return scene.callFunc("screenNode", id)
end function

function AppTest_state(scene as object) as object
    return scene.callFunc("debugState")
end function

function AppTest_join(arr as object) as string
    return arr.Join(" > ")
end function

function AppTest_newScene(seed as boolean) as object
    scene = CreateObject("roSGNode", "AppScene")
    scene.seedDemoSource = seed
    return scene
end function

' Starts the app past the welcome screen (any key skips it).
sub AppTest_start(scene as object)
    AppTest_press(scene, "OK")
end sub

sub Main()
    t = AppTest_new()

    ' ---- scenario 1: first run, no source ------------------------------------------------------------------------------
    t.begin("firstRun")
    AppTest_resetRegistry()
    scene = AppTest_newScene(false)
    t.eq("welcome", scene.screenName, "the app opens on the welcome screen")
    t.eq(true, AppTest_press(scene, "OK"), "a key skips the welcome")
    t.eq("noSource", scene.screenName, "no stored source -> the no-source screen")
    t.eq(true, scene.welcomeDone, "welcomeDone is raised")

    ' BACK at the root asks for the single Exit confirmation; BACK again dismisses it.
    t.eq(true, AppTest_press(scene, "back"), "BACK at the root is handled")
    t.eq(true, AppTest_state(scene).exitDialogOpen, "BACK at the root opens the Exit dialog")
    t.eq(true, AppTest_press(scene, "back"), "BACK on the dialog is handled")
    t.eq(false, AppTest_state(scene).exitDialogOpen, "BACK on the dialog dismisses it")
    t.eq("noSource", scene.screenName, "the screen is unchanged after cancelling the exit")

    AppTest_node(scene, "noSource").findNode("open").activated = true
    t.eq("settings", scene.screenName, "Open Settings goes through the admin gate (no PIN) to Settings")
    AppTest_press(scene, "back")
    t.eq("noSource", scene.screenName, "BACK pops Settings")
    AppTest_node(scene, "noSource").findNode("open").activated = true
    AppTest_node(scene, "settings").findNode("source").activated = true
    t.eq("sourceForm", scene.screenName, "editing the source asks the gate and opens the form")

    form = AppTest_node(scene, "sourceForm")
    form.entry = { field: "server", value: "http://demo.analo.invalid:8080" }
    form.entry = { field: "username", value: "demo" }
    form.entry = { field: "password", value: "demo-secret" }
    form.findNode("test").activated = true
    t.eq(true, form.findNode("status").text <> "", "testing the source shows a status")
    t.eq("The server accepted the connection.", form.findNode("status").text, "the demo probe answers ok")
    form.findNode("save").activated = true
    t.eq("picker", scene.screenName, "a saved source leads to the startup profile picker")
    t.eq("welcome > noSource > settings > noSource > settings > sourceForm > picker", AppTest_join(scene.navTrace), "screen sequence of the first run")

    ' ---- scenario 2: profile, live, hub navigation -------------------------------------------------------------------
    t.begin("session")
    t.eq(true, AppTest_press(scene, "back"), "BACK on the startup picker is handled")
    t.eq(true, AppTest_state(scene).exitDialogOpen, "the startup picker is a root: BACK asks to exit")
    AppTest_press(scene, "back")
    AppTest_press(scene, "OK")
    t.eq("live", scene.screenName, "choosing the default profile opens its start screen (Live)")
    live = AppTest_node(scene, "live")
    t.ok(live.categories.Count() > 0, "live receives authorized categories")
    t.eq(true, live.active, "live is active")
    ' BACK in live is the live screen's own single Exit dialog (ADR 013 A), not a pop.
    AppTest_press(scene, "back")
    t.eq("live", scene.screenName, "BACK in live keeps the live screen")
    AppTest_press(scene, "back")
    t.eq("live", scene.screenName, "BACK on the live exit dialog dismisses it")
    t.eq(false, AppTest_state(scene).exitDialogOpen, "the host dialog is not used for live")

    ' Quick menu -> Movies -> BACK -> Live.
    live.findNode("menu").activated = { id: "movies" }
    t.eq("movies", scene.screenName, "the quick menu opens Movies")
    t.eq("movies", AppTest_state(scene).shown, "Movies shows the browse screen once data is there")
    AppTest_press(scene, "back")
    t.eq("live", scene.screenName, "BACK pops Movies to Live")

    live.findNode("menu").activated = { id: "home" }
    t.eq("home", scene.screenName, "the quick menu opens Home")
    home = AppTest_node(scene, "home")
    home.findNode("topBar").selectedId = "series"
    t.eq("series", scene.screenName, "Home opens Series from the top bar")
    AppTest_press(scene, "back")
    t.eq("home", scene.screenName, "BACK pops Series to Home")
    home.findNode("topBar").selectedId = "profiles"
    t.eq("picker", scene.screenName, "Home opens the profile picker")
    AppTest_press(scene, "back")
    t.eq("home", scene.screenName, "BACK pops the picker to Home")

    ' ---- scenario 3: movie detail and playback, progress ---------------------------------------------------------------
    t.begin("movie")
    home.findNode("topBar").selectedId = "movies"
    movies = AppTest_node(scene, "movies")
    t.ok(movies <> invalid and AppTest_state(scene).shown = "movies", "Movies is shown")
    movies.findNode("grid").itemSelected = 0
    t.eq("detail", scene.screenName, "OK on a poster opens the detail")
    detail = AppTest_node(scene, "detail")
    t.eq("loaded", detail.loadState, "a movie detail loads at once")
    play = detail.findNode("actions").getChild(0)
    play.activated = true
    t.eq("player", scene.screenName, "Play opens the player")
    player = AppTest_node(scene, "player")
    t.ok(player.request.url <> "", "the player has a resolved URL")
    t.ok(player.request.id <> "", "the player knows the content id")
    AppTest_press(scene, "back")
    t.eq("detail", scene.screenName, "BACK leaves the player to the detail")
    AppTest_press(scene, "back")
    t.eq("movies", scene.screenName, "BACK leaves the detail to Movies")

    ' ---- scenario 4: series detail with episodes --------------------------------------------------------------------------
    t.begin("series")
    AppTest_press(scene, "back")
    t.eq("home", scene.screenName, "BACK to Home")
    home.findNode("topBar").selectedId = "series"
    series = AppTest_node(scene, "series")
    series.findNode("grid").itemSelected = 0
    t.eq("detail", scene.screenName, "OK on a series opens the detail")
    sd = AppTest_node(scene, "detail")
    t.eq("loaded", sd.loadState, "series detail (seasons and episodes) loaded from the demo data")
    t.ok(sd.findNode("episodes").content.getChildCount() > 0, "the episode list is filled")
    t.eq(2, sd.findNode("seasons").getChildCount(), "one button per season")
    sd.findNode("actions").getChild(0).activated = true
    t.eq("player", scene.screenName, "Play on a series opens the player for an episode")
    t.ok(Left(AppTest_node(scene, "player").request.id, 11) = "xt:episode:", "the player plays an episode id")
    AppTest_press(scene, "back")
    t.eq("detail", scene.screenName, "BACK leaves the episode player to the series detail")
    AppTest_press(scene, "back")
    t.eq("series", scene.screenName, "BACK pops the series detail")

    ' ---- scenario 5: favorites, language ------------------------------------------------------------------------------
    t.begin("favorites")
    AppTest_press(scene, "back")
    t.eq("home", scene.screenName, "BACK to Home")
    home.findNode("topBar").selectedId = "live"
    t.eq("live", scene.screenName, "Home opens Live (revisiting the root)")
    live2 = AppTest_node(scene, "live")
    t.eq(0, AppTest_state(scene).favorites, "no favorites yet")
    live2.findNode("menu").activated = { id: "favorite" }
    t.eq(1, AppTest_state(scene).favorites, "the quick menu star stores a favorite")
    live2.findNode("menu").activated = { id: "favorite" }
    t.eq(0, AppTest_state(scene).favorites, "and removes it again")

    t.begin("language")
    live2.findNode("menu").activated = { id: "settings" }
    t.eq("settings", scene.screenName, "an administrator reaches Settings from the quick menu")
    st = AppTest_node(scene, "settings")
    t.eq("Settings", st.findNode("title").text, "settings title in English")
    st.findNode("language").activated = true
    t.eq("es", AppTest_state(scene).language, "the language request switches to Spanish")
    t.eq("settings", scene.screenName, "the stack is kept after a language change")
    t.ok(AppTest_node(scene, "settings").findNode("title").text <> "Settings", "texts follow the new language")
    t.eq("es", CreateObject("roRegistrySection", "analo_ui").Read("language"), "the language is persisted")
    AppTest_node(scene, "settings").language = "es"
    AppTest_node(scene, "settings").findNode("language").activated = true
    t.eq("en", AppTest_state(scene).language, "and back to English")

    AppTest_restricted(t)
    AppTest_errors(t)
    AppTest_exit(t)
    AppTest_pin(t)
    AppTest_removeSource(t)
    print "RESULT passed=" + t.passed.ToStr() + " failed=" + t.failed.ToStr()
end sub

function AppTest_store() as object
    return AnaloStore_open(AnaloStore_createRegistryAdapter())
end function

sub AppTest_seed(sourceHost as string)
    AppTest_resetRegistry()
    store = AppTest_store()
    store.source.set({ type: "xtream", server: sourceHost, username: "demo", password: "demo" })
    store.profiles.save({ id: "a0000000000000000000000000000001", name: "Admin", role: "Administrator", avatar: 0, startScreen: "Live" })
    store.profiles.save({ id: "c0000000000000000000000000000002", name: "Kid", role: "Child", avatar: 1, startScreen: "Movies" })
end sub

' ---- scenario 6: a restricted profile only ever sees what is allowed; Continue watching; resume ---------------------
sub AppTest_restricted(t as object)
    t.begin("restricted")
    AppTest_seed("http://demo.analo.invalid")
    store = AppTest_store()
    kid = "c0000000000000000000000000000002"
    store.policy.set(kid, ["xt:vod:501", "xt:live:102"], [])
    store.progress.put(kid, { contentId: "xt:vod:501", positionMs: 600000, maxPositionMs: 600000, durationMs: 5400000, status: "InProgress", lastPlayedAt: 1000, hidden: false })
    ' A record for something the profile may not see must never show up.
    store.progress.put(kid, { contentId: "xt:vod:502", positionMs: 600000, maxPositionMs: 600000, durationMs: 5400000, status: "InProgress", lastPlayedAt: 2000, hidden: false })
    scene = AppTest_newScene(false)
    AppTest_press(scene, "OK")
    t.eq("picker", scene.screenName, "with a stored source the app goes straight to the profile picker")
    picker = AppTest_node(scene, "picker")
    t.eq(2, picker.profiles.Count(), "the picker lists both profiles")
    AppTest_press(scene, "right")
    AppTest_press(scene, "OK")
    t.eq("movies", scene.screenName, "the Child profile opens its start screen (Movies)")
    t.eq("home > movies", AppTest_join(AppTest_state(scene).stack), "Movies sits on the Home hub")
    movies = AppTest_node(scene, "movies")
    ids = []
    for each c in movies.categories
        for each it in c.items
            ids.Push(it.id)
        end for
    end for
    t.eq("xt:vod:501", AppTest_join(ids), "only the allowed movie reaches the screen")
    AppTest_press(scene, "back")
    t.eq("home", scene.screenName, "BACK pops Movies to Home (the root)")
    home = AppTest_node(scene, "home")
    t.eq(1, home.progress.Count(), "Home receives only the records of content the profile may see")
    t.eq(1, home.catalog.Count(), "only the allowed item is passed to Home")
    home.findNode("topBar").selectedId = "series"
    t.eq("series", scene.screenName, "Series can be opened")
    t.eq("seriesStatus", AppTest_state(scene).shown, "no allowed series: a status screen, not an empty browse")
    t.eq("Nothing is available in this profile yet. Ask an administrator.", AppTest_node(scene, "seriesStatus").findNode("messageLabel").text, "restricted profiles get the neutral restricted message")
    AppTest_press(scene, "back")
    t.eq(false, home.findNode("topBar").destinations.Count() = 0, "Home keeps its destinations")
    ' A child has no Settings destination, an administrator has.
    t.eq(false, AppTest_hasDest(home, "settings"), "a Child profile has no Settings entry")
    t.eq(true, AppTest_hasDest(home, "profiles"), "everyone has the Profiles entry")
end sub

function AppTest_hasDest(home as object, id as string) as boolean
    for each d in home.extraDestinations
        if d.id = id then return true
    end for
    return false
end function

' ---- scenario 7: error and retry; source probe failures ------------------------------------------------------------------
sub AppTest_errors(t as object)
    t.begin("errors")
    AppTest_seed("http://fail.analo.invalid")
    scene = AppTest_newScene(false)
    AppTest_press(scene, "OK")
    AppTest_press(scene, "OK")
    t.eq("live", scene.screenName, "the Administrator opens Live")
    t.eq("liveStatus", AppTest_state(scene).shown, "a failing source shows the status screen")
    st = AppTest_node(scene, "liveStatus")
    t.eq("The server rejected the credentials.", st.findNode("messageLabel").text, "the Android error text is shown")
    t.eq("Try again", st.findNode("action").text, "Retry is offered")
    st.findNode("action").activated = true
    t.eq("liveStatus", AppTest_state(scene).shown, "retrying a still failing source stays on the status screen")
end sub

' ---- scenario 9: the administrator PIN gates choosing an Administrator profile --------------------------------------------
function AppTest_session() as object
    s = { value: 0& }
    s.get = function() as longinteger
        return m.value
    end function
    s.set = sub(ms as longinteger)
        m.value = ms
    end sub
    return s
end function

sub AppTest_pin(t as object)
    t.begin("pin")
    AppTest_seed("http://demo.analo.invalid")
    adapter = AnaloStore_createRegistryAdapter()
    sec = Analo_AdminSecurity_create({ storage: Analo_AdminSecurity_registryStorage(adapter), clock: Analo_AdminSecurity_wallClockMs, session: AppTest_session() })
    t.eq(true, sec.setPin("1234"), "an administrator PIN is set")
    scene = AppTest_newScene(false)
    AppTest_press(scene, "OK")
    t.eq("picker", scene.screenName, "the picker shows at startup")
    t.eq(true, AppTest_node(scene, "picker").pinSet, "the picker knows a PIN is set (PIN tag on administrators)")
    AppTest_press(scene, "OK")
    t.eq(true, AppTest_state(scene).gatePending, "choosing the Administrator asks for the PIN")
    t.eq("picker", scene.screenName, "the profile is not opened before the PIN")
    scene.findNode("gate").findNode("pad").cancelled = true
    t.eq(false, AppTest_state(scene).gatePending, "cancelling the PIN pad ends the request")
    t.eq("picker", scene.screenName, "and the picker stays")
    AppTest_press(scene, "right")
    AppTest_press(scene, "OK")
    t.eq("movies", scene.screenName, "a Child profile needs no PIN")
end sub

' ---- scenario 10: removing the source returns to the no-source state ----------------------------------------------------------
sub AppTest_removeSource(t as object)
    t.begin("removeSource")
    AppTest_seed("http://demo.analo.invalid")
    scene = AppTest_newScene(false)
    AppTest_press(scene, "OK")
    AppTest_press(scene, "OK")
    t.eq("live", scene.screenName, "the Administrator opens Live")
    AppTest_node(scene, "live").findNode("menu").activated = { id: "settings" }
    AppTest_node(scene, "settings").removeSourceRequested = true
    t.eq("noSource", scene.screenName, "removing the source returns to the no-source screen")
    t.eq(invalid, AppTest_store().source.get(), "the stored source is gone")
end sub

' ---- scenario 8: exit confirmation ------------------------------------------------------------------------------------------
sub AppTest_exit(t as object)
    t.begin("exit")
    AppTest_seed("http://demo.analo.invalid")
    scene = AppTest_newScene(false)
    AppTest_press(scene, "OK")
    AppTest_press(scene, "back")
    t.eq(true, AppTest_state(scene).exitDialogOpen, "BACK at the picker root asks to exit")
    t.eq(false, scene.exitApp, "the app has not exited yet")
    AppTest_press(scene, "OK")
    t.eq(true, scene.exitApp, "confirming the dialog exits")
end sub
