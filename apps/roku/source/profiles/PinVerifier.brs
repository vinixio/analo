' ANALO profiles: administrator PIN verifier (stream S7a).
'
' The PIN itself is never stored or logged. A verifier record is { alg, iterations, saltHex, hashHex }, stored as
' "alg|iterations|saltHex|hashHex". Algorithm and iteration count are part of the record, so a later version can
' raise them: verify() uses the record's own values, and needsUpgrade() tells the caller to re-hash after a correct PIN.
'
' Algorithm "pbkdf2-hmac-sha256": PBKDF2 (RFC 8018) over roHMAC with SHA-256, one 32-byte block, written out here
' because BrightScript has no PBKDF2 object that is known to exist (the Phase 0 spike is measuring that, and the speed).
' It is the same construction as Android's PBKDF2WithHmacSHA256, so a native implementation could replace the loop
' and keep the record format. tests/run-profiles.mjs checks the output against Node's crypto.pbkdf2Sync.
'
' The default iteration count (10,000) is PROVISIONAL: Android uses 150,000, but nobody has measured roHMAC speed on a
' low-end Roku. Replace it with the spike result. It is a stored field, not a code assumption.
'
' Constant-time compare: the comparison visits every character and ORs the differences; it never returns early.
' Not verified: that BrightScript on a device keeps the timing flat (the interpreter gives no such guarantee).

function PinVerifier_algPbkdf2() as string
    return "pbkdf2-hmac-sha256"
end function

function PinVerifier_defaultIterations() as integer
    return 10000
end function

function PinPolicy_minLength() as integer
    return 4
end function

function PinPolicy_maxLength() as integer
    return 8
end function

' 4 to 8 ASCII digits.
function PinPolicy_isValidFormat(pin as dynamic) as boolean
    if not Analo_Type_isString(pin) then return false
    if Len(pin) < PinPolicy_minLength() or Len(pin) > PinPolicy_maxLength() then return false
    return CreateObject("roRegex", "^[0-9]+$", "").IsMatch(pin)
end function

function PinVerifier_xorByte(a as integer, b as integer) as integer
    return (a or b) - (a and b)
end function

' PBKDF2-HMAC-SHA256, first 32-byte block, as lowercase hex. saltHex is hex text.
function PinVerifier_pbkdf2Hex(pin as string, saltHex as string, iterations as integer) as string
    key = CreateObject("roByteArray")
    key.FromAsciiString(pin)
    hmac = CreateObject("roHMAC")
    if hmac.Setup("sha256", key) <> 0 then return ""
    msg = CreateObject("roByteArray")
    msg.FromHexString(saltHex + "00000001")
    u = hmac.Process(msg)
    acc = []
    for i = 0 to 31
        acc.Push(u[i])
    end for
    for n = 2 to iterations
        u = hmac.Process(u)
        for i = 0 to 31
            acc[i] = PinVerifier_xorByte(acc[i], u[i])
        end for
    end for
    out = CreateObject("roByteArray")
    for i = 0 to 31
        out.Push(acc[i])
    end for
    return LCase(out.ToHexString())
end function

' Constant-time equality of two strings (no early exit on the first difference).
function PinVerifier_constantTimeEquals(a as string, b as string) as boolean
    diff = 0
    if Len(a) <> Len(b) then diff = 1
    n = Len(a)
    if Len(b) > n then n = Len(b)
    for i = 1 to n
        ca = 0
        cb = 0
        if i <= Len(a) then ca = Asc(Mid(a, i, 1))
        if i <= Len(b) then cb = Asc(Mid(b, i, 1))
        diff = diff or PinVerifier_xorByte(ca, cb)
    end for
    return diff = 0
end function

' 32 hex characters from the platform's UUID generator (122 random bits), or from port.random() when given.
function PinVerifier_newSaltHex(random as dynamic) as string
    if random <> invalid then return random()
    uuid = CreateObject("roDeviceInfo").GetRandomUUID()
    return LCase(uuid.Replace("-", ""))
end function

' random: invalid, or a function returning a 32-character hex string (tests inject a fixed salt).
function PinVerifier_create(pin as string, iterations as integer, random as dynamic) as object
    salt = PinVerifier_newSaltHex(random)
    return { alg: PinVerifier_algPbkdf2(), iterations: iterations, saltHex: salt, hashHex: PinVerifier_pbkdf2Hex(pin, salt, iterations) }
end function

function PinVerifier_verify(pin as string, record as object) as boolean
    if record.alg <> PinVerifier_algPbkdf2() then return false
    if record.iterations < 1 then return false
    return PinVerifier_constantTimeEquals(PinVerifier_pbkdf2Hex(pin, record.saltHex, record.iterations), record.hashHex)
end function

' True when the record uses an older algorithm or fewer iterations than the current default (re-hash after a correct PIN).
function PinVerifier_needsUpgrade(record as object, targetIterations as integer) as boolean
    return record.alg <> PinVerifier_algPbkdf2() or record.iterations < targetIterations
end function

function PinVerifier_encode(record as object) as string
    return record.alg + "|" + record.iterations.ToStr() + "|" + record.saltHex + "|" + record.hashHex
end function

' Returns invalid for anything malformed (the caller then treats the PIN as not set only if the key is absent;
' see AdminSecurity: a corrupt record locks protected actions rather than disabling the PIN).
function PinVerifier_decode(text as dynamic) as dynamic
    if not Analo_Type_isString(text) then return invalid
    f = text.Split("|")
    if f.Count() <> 4 then return invalid
    re = CreateObject("roRegex", "^[0-9a-f]+$", "")
    if not re.IsMatch(f[2]) or not re.IsMatch(f[3]) then return invalid
    n = f[1].ToInt()
    if n < 1 or n.ToStr() <> f[1] then return invalid
    return { alg: f[0], iterations: n, saltHex: f[2], hashHex: f[3] }
end function
