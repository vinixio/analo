' Minimal test framework for the host-side runner (tests/run-home.mjs). Output protocol, one line each:
'   PASS <suite> :: <message>     FAIL <suite> :: <message>     INFO <text>     RESULT passed=<n> failed=<n>

function AnaloTest_new() as Object
    t = { passed: 0, failed: 0, suite: "" }
    t.begin = function(name as String)
        m.suite = name
    end function
    t.report = function(good as Boolean, msg as String)
        if good
            m.passed = m.passed + 1
            print "PASS " + m.suite + " :: " + msg
        else
            m.failed = m.failed + 1
            print "FAIL " + m.suite + " :: " + msg
        end if
    end function
    t.ok = function(cond as Boolean, msg as String)
        m.report(cond, msg)
    end function
    t.eq = function(expected as Dynamic, actual as Dynamic, msg as String)
        good = AnaloTest_same(expected, actual)
        if good
            m.report(true, msg)
        else
            m.report(false, msg + " (expected " + AnaloTest_show(expected) + ", got " + AnaloTest_show(actual) + ")")
        end if
    end function
    t.info = function(text as String)
        print "INFO " + text
    end function
    return t
end function

function AnaloTest_show(v as Dynamic) as String
    if v = invalid then return "invalid"
    ty = Type(v)
    if ty = "roArray" or ty = "roAssociativeArray" then return FormatJson(v)
    if ty = "Boolean" or ty = "roBoolean"
        if v then return "true"
        return "false"
    end if
    if ty = "String" or ty = "roString" then return Chr(34) + v + Chr(34)
    return Str(v).Trim()
end function

function AnaloTest_same(a as Dynamic, b as Dynamic) as Boolean
    if a = invalid or b = invalid
        if a = invalid and b = invalid then return true
        return false
    end if
    ta = Type(a)
    if ta = "roArray" or ta = "roAssociativeArray"
        if Type(b) <> ta then return false
        return FormatJson(a) = FormatJson(b)
    end if
    tb = Type(b)
    if tb = "roArray" or tb = "roAssociativeArray" then return false
    if (ta = "String" or ta = "roString") <> (tb = "String" or tb = "roString") then return false
    if (ta = "Boolean" or ta = "roBoolean") <> (tb = "Boolean" or tb = "roBoolean") then return false
    return a = b
end function
