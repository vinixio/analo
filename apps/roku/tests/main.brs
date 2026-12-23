' Entry point of the host-side test run. Not part of the channel package (bsconfig.json packages source/ and components/ only).
sub Main()
    TestInit()
    TestAuthorizationFixtures()
    TestProgressFixtures()
    TestDomainRules()
    print "RESULT passed=" + Str(m.passed).trim() + " failed=" + Str(m.failed).trim()
end sub
