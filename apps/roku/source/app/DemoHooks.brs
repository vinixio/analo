' Demo hooks, RELEASE STUB. The demo build (scripts/build-demo.mjs, simulator only) replaces this file and adds the demo
' catalog component and its synthetic data. In the release build, and in every normal build, nothing here does anything:
' the scene only calls these functions inside "#if DEMO_MODE", which the manifest keeps false.

function Demo_enabled() as boolean
    return false
end function

' Creates the demo catalog node (same interface as CatalogRepository), or invalid.
function Demo_createCatalog() as dynamic
    return invalid
end function

' Answers an HTTP request (source probe, series detail) without a network, or invalid.
function Demo_fetch(request as object) as dynamic
    return invalid
end function

' A synthetic source to seed in the demo build, or invalid.
function Demo_seedSource() as dynamic
    return invalid
end function

' Replaces a stream URL with the optional manifest override, or returns it unchanged.
function Demo_streamUrl(url as dynamic) as dynamic
    return url
end function
