package app.analo.android.data

import android.content.Context
import android.util.Base64
import app.analo.domain.security.LimiterState
import app.analo.domain.security.PinVerifier
import app.analo.domain.security.SecurityStorage

/** Stores only the salted PIN verifier and the failed-attempt state, never the PIN. */
class SecurityPrefs(context: Context) : SecurityStorage {
    private val prefs = context.getSharedPreferences("security", Context.MODE_PRIVATE)

    override fun loadVerifier(): PinVerifier? {
        val salt = prefs.getString("salt", null) ?: return null
        val hash = prefs.getString("hash", null) ?: return null
        return runCatching {
            PinVerifier(prefs.getInt("iterations", 0), Base64.decode(salt, Base64.NO_WRAP), Base64.decode(hash, Base64.NO_WRAP))
        }.getOrNull()?.takeIf { it.iterations > 0 }
    }

    override fun saveVerifier(verifier: PinVerifier) {
        prefs.edit()
            .putInt("iterations", verifier.iterations)
            .putString("salt", Base64.encodeToString(verifier.salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(verifier.hash, Base64.NO_WRAP))
            .commit()
    }

    override fun loadLimiter() = LimiterState(prefs.getInt("failures", 0), prefs.getLong("lockedUntil", 0))

    // commit(), not apply(): a lockout must be durable before the next attempt is evaluated.
    override fun saveLimiter(state: LimiterState) {
        prefs.edit().putInt("failures", state.failures).putLong("lockedUntil", state.lockedUntilMs).commit()
    }
}
