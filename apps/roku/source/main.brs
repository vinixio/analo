' ANALO for Roku: entry point. Planning in docs/ROKU.md. The scene (components/scenes/AppScene) owns every screen.
sub Main(args as dynamic)
    screen = CreateObject("roSGScreen")
    port = CreateObject("roMessagePort")
    screen.setMessagePort(port)
    scene = screen.CreateScene("AppScene")
    scene.observeField("exitApp", port)
#if DEMO_MODE
    ' Simulator-only demo build: a synthetic source is seeded unless the launch argument "nosource" is present.
    seed = true
    if args <> invalid then
        if args.DoesExist("nosource") then seed = false
    end if
    scene.seedDemoSource = seed
#end if
    screen.show()

    while true
        msg = wait(0, port)
        if type(msg) = "roSGScreenEvent" and msg.isScreenClosed() then return
        if type(msg) = "roSGNodeEvent" then
            if msg.getField() = "exitApp" and msg.getData() = true then
                screen.close()
                return
            end if
        end if
    end while
end sub
