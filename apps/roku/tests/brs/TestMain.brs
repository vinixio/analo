' Entry point of the host-side test run (tests/run.mjs). Prints ANALO_TEST_RESULT for the runner to parse.
sub main()
    Test_begin()
    M3u_runTests()
    Xt_runTests()
    ga = GetGlobalAA()
    print "ANALO_TEST_RESULT passed=" + Str(ga.testPassed).Trim() + " failed=" + Str(ga.testFailed).Trim()
end sub
