' HttpTask: runs one request on a Task thread and publishes the result. See HttpTask.xml.

sub init()
    m.top.functionName = "runTask"
end sub

sub runTask()
    ga = GetGlobalAA()
    ga.cancelled = false
    req = m.top.request
    if req = invalid or GetInterface(req.url, "ifString") = invalid then
        m.top.response = Http_failure("badRequest", 0, "<invalid>")
        return
    end if
    port = Http_createDevicePort()
    port.nodeEventHandler = HttpTask_onNodeEvent
    m.top.observeField("cancel", port.msgPort)
    result = Http_fetchSync(port, req, 200, HttpTask_isCancelled)
    response = {
        ok: result.ok
        status: result.status
        code: result.code
        localeKey: result.localeKey
        bytes: result.bytes
        body: result.body
        file: result.file
        host: result.host
    }
    if result.ok and req.parseJson = true then
        parsed = Http_readJson(result, 0)
        response.body = ""
        response.file = ""
        if parsed.ok then
            response.json = parsed.json
        else
            response.ok = false
            response.code = parsed.code
            response.localeKey = parsed.localeKey
        end if
    end if
    m.top.response = response
end sub

' Called as a method of the port: `m` is the port here, so the flag goes through the global AA.
sub HttpTask_onNodeEvent(msg as Object)
    if msg.getField() = "cancel" and msg.getData() = true then GetGlobalAA().cancelled = true
end sub

function HttpTask_isCancelled() as Boolean
    return GetGlobalAA().cancelled = true
end function
