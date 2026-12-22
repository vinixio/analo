package app.analo.android.data

import android.content.Context
import android.content.pm.PackageManager
import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import app.analo.domain.account.AccountRules
import app.analo.domain.account.AccountSession
import app.analo.providers.AuthTokens
import app.analo.providers.FirebaseAuthApi
import app.analo.providers.FirebaseAuthConfig
import app.analo.providers.JsonPoster
import app.analo.providers.sync.JsonGetter
import app.analo.providers.PostResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OkHttp implementation of [JsonPoster] and [JsonGetter]. Bodies carry passwords, so nothing here is ever logged. */
class OkHttpJsonPoster(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build(),
) : JsonPoster, JsonGetter {
    override suspend fun post(url: String, json: String, headers: Map<String, String>): PostResponse {
        val type = (headers["Content-Type"] ?: "application/json").toMediaType()
        val builder = Request.Builder().url(url).post(json.toRequestBody(type))
        headers.forEach { (k, v) -> if (k != "Content-Type") builder.header(k, v) }
        return execute(builder.build())
    }

    override suspend fun get(url: String, headers: Map<String, String>): PostResponse {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder.build())
    }

    /**
     * Reading the body can fail too (connection dropped mid-way). Every failure must resume the continuation: an
     * exception escaping onResponse is only logged by OkHttp and would leave the caller suspended forever.
     */
    private suspend fun execute(request: Request): PostResponse = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val result = try {
                        val source = it.body.source()
                        source.request(MAX_BODY + 1)
                        Result.success(PostResponse(it.code, if (source.buffer.size > MAX_BODY) "" else source.readUtf8()))
                    } catch (e: IOException) {
                        Result.failure(e)
                    } catch (e: RuntimeException) {
                        Result.failure(IOException("unreadable response", e))
                    }
                    if (cont.isActive) result.fold({ v -> cont.resume(v) }, { e -> cont.resumeWithException(e) })
                }
            }
        })
    }

    private companion object { const val MAX_BODY = 8L * 1024 * 1024 }
}

sealed interface AccountState {
    /** No Firebase key in this build: the account feature is off and everything works locally. */
    data object NotConfigured : AccountState
    data object SignedOut : AccountState
    data class SignedIn(val session: AccountSession) : AccountState
}

/**
 * Optional cloud account (docs/ACCOUNTS_AND_SYNC.md). Local data stays the source of truth: signing in or out never
 * changes profiles, the admin PIN or what a profile may watch. Only the refresh token is stored, encrypted with the
 * Keystore key; the ID token lives in memory for the one call that needs it.
 */
class AccountRepository(
    context: Context,
    private val api: FirebaseAuthApi,
    configured: Boolean,
) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(initial(configured))
    val state: StateFlow<AccountState> = _state

    private fun initial(configured: Boolean): AccountState {
        if (!configured) return AccountState.NotConfigured
        val uid = prefs.getString("uid", null)
        val email = prefs.getString("email", null)
        val token = prefs.getString("refresh", null)
        return if (uid != null && email != null && token != null) AccountState.SignedIn(AccountSession(uid, email)) else AccountState.SignedOut
    }

    suspend fun signUp(email: String, password: String, adultConfirmed: Boolean): AccountResult<AccountSession> {
        if (_state.value is AccountState.NotConfigured) return AccountResult.Failed(AccountError.NotConfigured)
        AccountRules.validateSignUp(email, password, adultConfirmed)?.let { return AccountResult.Failed(it) }
        val result = api.signUp(AccountRules.normalizeEmail(email), password)
        if (result is AccountResult.Ok) {
            // Best effort: a verification mail helps recovery; failing to send it must not undo the account.
            api.sendEmailVerification(result.value.idToken)
        }
        return finish(result)
    }

    suspend fun signIn(email: String, password: String): AccountResult<AccountSession> {
        if (_state.value is AccountState.NotConfigured) return AccountResult.Failed(AccountError.NotConfigured)
        AccountRules.validateSignIn(email, password)?.let { return AccountResult.Failed(it) }
        return finish(api.signIn(AccountRules.normalizeEmail(email), password))
    }

    suspend fun sendPasswordReset(email: String): AccountResult<Unit> {
        if (!AccountRules.isValidEmail(email)) return AccountResult.Failed(AccountError.InvalidEmail)
        // Same outcome whether or not the address has an account (the server does not reveal it either).
        return when (val r = api.sendPasswordReset(AccountRules.normalizeEmail(email))) {
            is AccountResult.Failed -> if (r.error == AccountError.WrongCredentials) AccountResult.Ok(Unit) else r
            else -> r
        }
    }

    /** Short-lived access to the cloud for the signed-in account. Never stored; ID tokens live only in memory. */
    class Credentials(val uid: String, val idToken: String) { override fun toString() = "Credentials(uid=$uid)" }

    private val tokenLock = Mutex()

    /** Bumped on every sign-in and sign-out, so a refresh that was in flight cannot revive a session that has ended. */
    @Volatile private var sessionGeneration = 0
    @Volatile private var cached: Triple<Credentials, Long, Int>? = null

    suspend fun credentials(now: Long = System.currentTimeMillis()): AccountResult<Credentials> = tokenLock.withLock {
        val generation = sessionGeneration
        cached?.takeIf { it.third == generation && it.second - TOKEN_MARGIN_MS > now }?.let { return AccountResult.Ok(it.first) }
        val uid = prefs.getString("uid", null)
        val refresh = prefs.getString("refresh", null)?.let { runCatching { SecretCipher.decrypt(it) }.getOrNull() }
        if (uid == null || refresh == null) return AccountResult.Failed(AccountError.WrongCredentials)
        when (val r = api.refresh(refresh)) {
            is AccountResult.Failed -> r
            is AccountResult.Ok -> {
                if (r.value.uid != uid || generation != sessionGeneration) return AccountResult.Failed(AccountError.WrongCredentials)
                val c = Credentials(uid, r.value.idToken)
                cached = Triple(c, now + r.value.expiresInSeconds * 1000, generation)
                // Firebase may rotate the refresh token; keep the newest one.
                if (r.value.refreshToken != refresh) prefs.edit().putString("refresh", SecretCipher.encrypt(r.value.refreshToken)).commit()
                AccountResult.Ok(c)
            }
        }
    }

    fun signOut() {
        sessionGeneration++
        cached = null
        prefs.edit().clear().commit()
        if (_state.value !is AccountState.NotConfigured) _state.value = AccountState.SignedOut
    }

    /**
     * Deletes the account: first [purge] removes the cloud data (so nothing is orphaned), then the sign-in account itself,
     * then the local session is forgotten. Local profiles and data are untouched. If the purge fails nothing is deleted.
     */
    suspend fun deleteAccount(purge: suspend (Credentials) -> Boolean): AccountResult<Unit> {
        val creds = when (val c = credentials()) {
            is AccountResult.Ok -> c.value
            is AccountResult.Failed -> return c
        }
        if (!purge(creds)) return AccountResult.Failed(AccountError.RemoteDataNotDeleted)
        return when (val r = api.deleteAccount(creds.idToken)) {
            is AccountResult.Ok -> { signOut(); r }
            is AccountResult.Failed -> r
        }
    }

    private fun finish(result: AccountResult<AuthTokens>): AccountResult<AccountSession> = when (result) {
        is AccountResult.Failed -> result
        is AccountResult.Ok -> {
            val t = result.value
            val session = AccountSession(t.uid, t.email)
            sessionGeneration++
            cached = null
            prefs.edit().putString("uid", t.uid).putString("email", t.email).putString("refresh", SecretCipher.encrypt(t.refreshToken)).commit()
            _state.value = AccountState.SignedIn(session)
            AccountResult.Ok(session)
        }
    }

    companion object {
        private const val TOKEN_MARGIN_MS = 60_000L

        fun create(context: Context, apiKey: String, authBaseOverride: String): AccountRepository {
            val base = authBaseOverride.trim().trimEnd('/')
            val config = FirebaseAuthConfig(
                apiKey = apiKey,
                identityBase = if (base.isEmpty()) "https://identitytoolkit.googleapis.com/v1" else "$base/identitytoolkit/v1",
                tokenBase = if (base.isEmpty()) "https://securetoken.googleapis.com/v1" else "$base/securetoken/v1",
                androidPackage = context.packageName,
                androidCertSha1 = certSha1(context),
            )
            return AccountRepository(context, FirebaseAuthApi(config, OkHttpJsonPoster()), config.isConfigured)
        }

        /** SHA-1 of the signing certificate, sent like the Firebase SDK does so an app-restricted API key accepts the call. */
        private fun certSha1(context: Context): String? = runCatching {
            val pm = context.packageManager
            val cert: ByteArray? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()?.toByteArray()
            }
            cert?.let { c -> MessageDigest.getInstance("SHA-1").digest(c).joinToString("") { "%02X".format(it) } }
        }.getOrNull()
    }
}
