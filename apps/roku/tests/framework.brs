' Minimal assertion helpers for the host-side test run (brs-node). Test-only code: it prints, which the domain never does.
' Output protocol read by tests/run.mjs: "PASS <name>", "FAIL <name> :: <detail>" and one final "RESULT passed=N failed=M".

sub TestInit()
    m.passed = 0
    m.failed = 0
end sub

sub TestCheck(name as string, ok as boolean, detail = "" as string)
    if ok then
        m.passed = m.passed + 1
        print "PASS " + name
    else
        m.failed = m.failed + 1
        print "FAIL " + name + " :: " + detail
    end if
end sub

sub TestEqual(name as string, expected as dynamic, actual as dynamic)
    ok = TestValuesEqual(expected, actual)
    TestCheck(name, ok, "expected " + TestShow(expected) + " but got " + TestShow(actual))
end sub

' Deep equality for strings, numbers, booleans, invalid, arrays (ordered) and associative arrays (unordered keys).
' Associative array keys are compared case-insensitively, as the platform does; ids are only ever values here.
function TestValuesEqual(a as dynamic, b as dynamic) as boolean
    ta = type(a)
    tb = type(b)
    if ta = "roArray" and tb = "roArray" then
        if a.count() <> b.count() then return false
        for i = 0 to a.count() - 1
            if not TestValuesEqual(a[i], b[i]) then return false
        end for
        return true
    end if
    if ta = "roAssociativeArray" and tb = "roAssociativeArray" then
        if a.count() <> b.count() then return false
        for each key in a
            if not b.doesExist(key) then return false
            if not TestValuesEqual(a[key], b[key]) then return false
        end for
        return true
    end if
    if a = invalid or b = invalid then return a = invalid and b = invalid
    if Analo_Type_isNumber(a) and Analo_Type_isNumber(b) then return a = b
    if Analo_Type_isString(a) and Analo_Type_isString(b) then return a = b
    if Analo_Type_isBoolean(a) and Analo_Type_isBoolean(b) then return a = b
    return false
end function

function TestShow(v as dynamic) as string
    if v = invalid then return "invalid"
    t = type(v)
    if t = "roArray" then
        parts = []
        for each item in v
            parts.push(TestShow(item))
        end for
        return "[" + parts.join(",") + "]"
    end if
    if t = "roAssociativeArray" then
        return FormatJson(v)
    end if
    return Box(v).toStr()
end function

function TestLoadFixture(fileName as string) as object
    text = ReadAsciiFile("ext1:/" + fileName)
    if text = "" then
        TestCheck("fixture " + fileName + " loads", false, "empty or missing")
        return {}
    end if
    json = ParseJson(text)
    if json = invalid then
        TestCheck("fixture " + fileName + " parses", false, "invalid JSON")
        return {}
    end if
    return json
end function
