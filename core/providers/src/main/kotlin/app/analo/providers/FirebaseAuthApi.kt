package app.analo.providers

import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.IOException

data class PostResponse(val code: Int, val body: String)

/** POSTs JSON and returns status and body for any HTTP status. Network failures throw [IOException]. */
fun interface JsonPoster {
    suspend fun post(url: String, json: String, headers: Map<String, String>): PostResponse
}

/** Public client configuration. The API key is not a secret but is kept out of the repository (see backend/firebase/README.md). */
data class FirebaseAuthConfig(
    val apiKey: String,
    val identityBase: String = "https://identitytoolkit.googleapis.com/v1",
    val tokenBase: String = "https://securetoken.googleapis.com/v1",
    val androidPackage: String? = null,
    val androidCertSha1: String? = null,
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank()
}

/** Tokens of one sign-in. Never logged, never shown, and not part of the domain model. */
class AuthTokens(val uid: String, val email: String, val idToken: String, val refreshToken: String, val expiresInSeconds: Long = 3600) {
    override fun toString() = "AuthTokens(uid=$uid)"
}

/** Firebase Authentication over its public REST API (email and password only). No SDK and no Google Play services needed. */
class FirebaseAuthApi(private val config: FirebaseAuthConfig, private val poster: JsonPoster) {

    suspend fun signUp(email: String, password: String): AccountResult<AuthTokens> =
        credentials("accounts:signUp", email, password)

    suspend fun signIn(email: String, password: String): AccountResult<AuthTokens> =
        credentials("accounts:signInWithPassword", email, password)

    /** Exchanges a refresh token for a fresh ID token. */
    suspend fun refresh(refreshToken: String): AccountResult<AuthTokens> = call(
        "${config.tokenBase}/token?key=${config.apiKey}",
        "grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(refreshToken, "UTF-8"),
        form = true,
    ) { o ->
        AuthTokens(
            uid = o.str("user_id") ?: return@call null,
            email = "",
            idToken = o.str("id_token") ?: return@call null,
            refreshToken = o.str("refresh_token") ?: refreshToken,
            expiresInSeconds = o.str("expires_in")?.toLongOrNull() ?: 3600,
        )
    }

    suspend fun sendPasswordReset(email: String): AccountResult<Unit> = unit(
        "accounts:sendOobCode",
        buildJsonObject { put("requestType", "PASSWORD_RESET"); put("email", email) },
    )

    suspend fun sendEmailVerification(idToken: String): AccountResult<Unit> = unit(
        "accounts:sendOobCode",
        buildJsonObject { put("requestType", "VERIFY_EMAIL"); put("idToken", idToken) },
    )

    suspend fun deleteAccount(idToken: String): AccountResult<Unit> = unit(
        "accounts:delete",
        buildJsonObject { put("idToken", idToken) },
    )

    private suspend fun credentials(path: String, email: String, password: String): AccountResult<AuthTokens> = call(
        "${config.identityBase}/$path?key=${config.apiKey}",
        buildJsonObject { put("email", email); put("password", password); put("returnSecureToken", true) }.toString(),
        form = false,
    ) { o ->
        AuthTokens(
            uid = o.str("localId") ?: return@call null,
            email = o.str("email") ?: email,
            idToken = o.str("idToken") ?: return@call null,
            refreshToken = o.str("refreshToken") ?: return@call null,
            expiresInSeconds = o.str("expiresIn")?.toLongOrNull() ?: 3600,
        )
    }

    private suspend fun unit(path: String, body: JsonObject): AccountResult<Unit> =
        call("${config.identityBase}/$path?key=${config.apiKey}", body.toString(), form = false) { Unit }

    private suspend fun <T> call(url: String, body: String, form: Boolean, parse: (JsonObject) -> T?): AccountResult<T> {
        if (!config.isConfigured) return AccountResult.Failed(AccountError.NotConfigured)
        val headers = buildMap {
            put("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json")
            config.androidPackage?.let { put("X-Android-Package", it) }
            config.androidCertSha1?.let { put("X-Android-Cert", it) }
        }
        val response = try {
            poster.post(url, body, headers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return AccountResult.Failed(AccountError.Network)
        } catch (e: Exception) {
            return AccountResult.Failed(AccountError.Unknown)
        }
        val json = runCatching { Json.parseToJsonElement(response.body).jsonObject }.getOrNull()
        if (response.code in 200..299) {
            val value = json?.let(parse) ?: return AccountResult.Failed(AccountError.Unknown)
            return AccountResult.Ok(value)
        }
        return AccountResult.Failed(mapError(json))
    }

    internal fun mapError(json: JsonObject?): AccountError {
        val message = (json?.get("error") as? JsonObject)?.str("message").orEmpty()
        return when {
            message.startsWith("EMAIL_EXISTS") -> AccountError.EmailInUse
            message.startsWith("WEAK_PASSWORD") -> AccountError.WeakPassword
            message.startsWith("INVALID_EMAIL") -> AccountError.InvalidEmail
            message.startsWith("TOO_MANY_ATTEMPTS") -> AccountError.TooManyAttempts
            // Unknown email, wrong password and disabled user look the same on purpose: no account enumeration.
            message.startsWith("EMAIL_NOT_FOUND") || message.startsWith("INVALID_PASSWORD") ||
                message.startsWith("INVALID_LOGIN_CREDENTIALS") || message.startsWith("USER_DISABLED") ||
                message.startsWith("INVALID_REFRESH_TOKEN") || message.startsWith("TOKEN_EXPIRED") ||
                message.startsWith("USER_NOT_FOUND") || message.startsWith("CREDENTIAL_TOO_OLD_LOGIN_AGAIN") -> AccountError.WrongCredentials
            else -> AccountError.Unknown
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
