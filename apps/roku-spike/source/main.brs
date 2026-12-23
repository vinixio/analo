' ANALO Roku Phase 0 spike: diagnostic channel, not product code. See README.md.
sub Main(args as dynamic)
    screen = CreateObject("roSGScreen")
    port = CreateObject("roMessagePort")
    screen.setMessagePort(port)
    scene = screen.CreateScene("SpikeScene")
    screen.show()
    if type(args) = "roAssociativeArray" then scene.launchArgs = args

    while true
        msg = wait(0, port)
        if type(msg) = "roSGScreenEvent" and msg.isScreenClosed() then return
    end while
end sub
