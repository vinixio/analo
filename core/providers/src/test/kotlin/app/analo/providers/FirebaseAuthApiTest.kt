package app.analo.providers

import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FirebaseAuthApiTest {
    private class Fake(val code: Int, val body: String, val fail: Boolean = false) : JsonPoster {
        var url = ""; var json = ""; var headers: Map<String, String> = emptyMap()
        override suspend fun post(url: String, json: String, headers: Map<String, String>): PostResponse {
            if (fail) throw IOException("offline")
            this.url = url; this.json = json; this.headers = headers
            return PostResponse(code, body)
        }
    }

    private fun api(f: JsonPoster, key: String = "K") = FirebaseAuthApi(FirebaseAuthConfig(key, androidPackage = "app.analo.dev", androidCertSha1 = "AA:BB"), f)

    @Test fun `sign in parses tokens and sends the expected request`() = runTest {
        val f = Fake(200, """{"localId":"u1","email":"a@b.co","idToken":"ID","refreshToken":"RT","expiresIn":"3600"}""")
        val r = api(f).signIn("a@b.co", "pw") as AccountResult.Ok
        assertEquals("u1", r.value.uid)
        assertEquals("RT", r.value.refreshToken)
        assertTrue("accounts:signInWithPassword?key=K" in f.url)
        assertEquals("app.analo.dev", f.headers["X-Android-Package"])
        assertEquals("AA:BB", f.headers["X-Android-Cert"])
    }

    @Test fun `tokens never appear in toString`() {
        val t = AuthTokens("u1", "a@b.co", "SECRET-ID", "SECRET-REFRESH")
        assertTrue("SECRET" !in t.toString() && "a@b.co" !in t.toString())
    }

    @Test fun `server errors map to account errors`() = runTest {
        suspend fun err(msg: String) = (api(Fake(400, """{"error":{"message":"$msg"}}""")).signUp("a@b.co", "pw") as AccountResult.Failed).error
        assertEquals(AccountError.EmailInUse, err("EMAIL_EXISTS"))
        assertEquals(AccountError.WeakPassword, err("WEAK_PASSWORD : Password should be at least 6 characters"))
        assertEquals(AccountError.TooManyAttempts, err("TOO_MANY_ATTEMPTS_TRY_LATER"))
        assertEquals(AccountError.WrongCredentials, err("INVALID_LOGIN_CREDENTIALS"))
        assertEquals(AccountError.WrongCredentials, err("EMAIL_NOT_FOUND"))
        assertEquals(AccountError.Unknown, err("SOMETHING_NEW"))
    }

    @Test fun `network failure and missing key are reported without calling out`() = runTest {
        assertEquals(AccountError.Network, (api(Fake(0, "", fail = true)).signIn("a@b.co", "pw") as AccountResult.Failed).error)
        val f = Fake(200, "{}")
        assertEquals(AccountError.NotConfigured, (api(f, key = "").signIn("a@b.co", "pw") as AccountResult.Failed).error)
        assertEquals("", f.url)
    }

    @Test fun `refresh uses the token endpoint with a form body`() = runTest {
        val f = Fake(200, """{"user_id":"u1","id_token":"ID2","refresh_token":"RT2"}""")
        val r = api(f).refresh("RT") as AccountResult.Ok
        assertEquals("ID2", r.value.idToken)
        assertEquals("application/x-www-form-urlencoded", f.headers["Content-Type"])
        assertTrue(f.json.startsWith("grant_type=refresh_token"))
    }
}
