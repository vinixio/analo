' Minimal test helpers for the host-side runner (tests/run.mjs). Counters live in the global AA.

sub Test_begin()
    ga = GetGlobalAA()
    ga.testPassed = 0
    ga.testFailed = 0
end sub

sub Test_check(condition as Boolean, label as String)
    ga = GetGlobalAA()
    if condition then
        ga.testPassed = ga.testPassed + 1
    else
        ga.testFailed = ga.testFailed + 1
        print "ANALO_TEST_FAIL " + label
    end if
end sub

' Compares scalars, treating two invalid values as equal.
sub Test_equal(actual as Dynamic, expected as Dynamic, label as String)
    same = false
    if actual = invalid and expected = invalid then
        same = true
    else if actual <> invalid and expected <> invalid then
        if Type(actual) <> "roArray" and Type(expected) <> "roArray" then
            if Type(actual) <> "roAssociativeArray" and Type(expected) <> "roAssociativeArray" then same = (actual = expected)
        end if
    end if
    if not same then print "ANALO_TEST_DETAIL " + label + ": got <" + Test_show(actual) + "> expected <" + Test_show(expected) + ">"
    Test_check(same, label)
end sub

function Test_show(v as Dynamic) as String
    if v = invalid then return "invalid"
    t = Type(v)
    if t = "roArray" or t = "roAssociativeArray" then return "<" + t + ">"
    if t = "Boolean" or t = "roBoolean" then
        if v then return "true"
        return "false"
    end if
    if t = "String" or t = "roString" then return v
    return Str(v).Trim()
end function

sub Test_equalRows(actual as Object, expected as Object, label as String)
    Test_equal(actual.Count(), expected.Count(), label + " (length)")
    if actual.Count() <> expected.Count() then return
    for i = 0 to expected.Count() - 1
        Test_equal(actual[i], expected[i], label + "[" + Str(i).Trim() + "]")
    end for
end sub

function Test_readJson(path as String) as Dynamic
    text = ReadAsciiFile(path)
    return ParseJson(text)
end function

function Test_joinLines(lines as Object) as String
    out = ""
    for i = 0 to lines.Count() - 1
        if i > 0 then out = out + Chr(10)
        out = out + lines[i]
    end for
    return out
end function
