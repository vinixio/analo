' The same contract is checked against the in-memory fake and against the real adapter (roRegistry as simulated
' by the host interpreter). The real adapter has NOT been exercised on a Roku device.
sub SpecAdapterContract(t as Object, name as String, adapter as Object)
    t.begin("adapter(" + name + ")")
    sa = "a_t_one"
    sb = "a_t_two"
    t.ok(adapter.read(sa, "k") = invalid, "missing key reads as invalid")
    t.ok(adapter.write(sa, "k", "v1"), "write")
    t.ok(adapter.write(sa, "k2", "v2"), "write second key")
    t.ok(adapter.write(sb, "k", "other"), "write other section")
    t.eq("v1", adapter.read(sa, "k"), "read back")
    t.eq("other", adapter.read(sb, "k"), "sections are independent")
    t.eq(2, adapter.keys(sa).Count(), "key list")
    t.eq(0, adapter.keys("a_t_none").Count(), "unknown section has no keys")
    t.ok(adapter.flush(), "flush")
    adapter.write(sa, "k", "v3")
    t.eq("v3", adapter.read(sa, "k"), "overwrite")
    adapter.delete(sa, "k")
    t.ok(adapter.read(sa, "k") = invalid, "delete key")
    found = false
    for each s in adapter.sections()
        if s = sb then found = true
    end for
    t.ok(found, "section listed")
    adapter.deleteSection(sb)
    adapter.deleteSection(sa)
    adapter.flush()
    t.eq(0, adapter.keys(sa).Count(), "deleteSection clears keys")
end sub
