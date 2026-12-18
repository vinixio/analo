package app.analo.domain.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Salted PBKDF2 verifier. The PIN itself is never stored. */
class PinVerifier(val iterations: Int, val salt: ByteArray, val hash: ByteArray)

object PinPolicy {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    fun isValidFormat(pin: String) = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it in '0'..'9' }
}

object PinHasher {
    /** Calibrated for a household control on low-powered TV hardware; stored per record so it can be raised later. */
    const val DEFAULT_ITERATIONS = 150_000

    fun create(pin: String, iterations: Int = DEFAULT_ITERATIONS, random: SecureRandom = SecureRandom()): PinVerifier {
        val salt = ByteArray(16).also(random::nextBytes)
        return PinVerifier(iterations, salt, derive(pin, salt, iterations))
    }

    fun verify(pin: String, verifier: PinVerifier): Boolean =
        MessageDigest.isEqual(derive(pin, verifier.salt, verifier.iterations), verifier.hash)

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, iterations, 256)).encoded
}

/** Durable failed-attempt state: survives process death so restarting the app does not reset a lockout. */
data class LimiterState(val failures: Int = 0, val lockedUntilMs: Long = 0)

object AttemptLimiter {
    const val FREE_ATTEMPTS = 5
    private const val BASE_LOCK_MS = 30_000L
    private const val MAX_LOCK_MS = 15 * 60_000L

    fun remainingLockMs(state: LimiterState, now: Long) = maxOf(0L, state.lockedUntilMs - now)

    fun afterFailure(state: LimiterState, now: Long): LimiterState {
        val failures = state.failures + 1
        val lock = if (failures >= FREE_ATTEMPTS) minOf(BASE_LOCK_MS shl (failures - FREE_ATTEMPTS).coerceAtMost(5), MAX_LOCK_MS) else 0L
        return LimiterState(failures, if (lock > 0) now + lock else 0L)
    }
}

interface SecurityStorage {
    fun loadVerifier(): PinVerifier?
    fun saveVerifier(verifier: PinVerifier)
    fun loadLimiter(): LimiterState
    fun saveLimiter(state: LimiterState)
}

sealed interface PinResult {
    data object Success : PinResult
    data class Wrong(val attemptsBeforeLock: Int) : PinResult
    data class Locked(val remainingMs: Long) : PinResult
    data object NotSet : PinResult
}

/**
 * Administrator PIN and in-memory admin session. The session is deliberately not persisted:
 * a restart never retains privileges (ARCHITECTURE.md section 8).
 */
class AdminSecurity(
    private val storage: SecurityStorage,
    private val clock: () -> Long,
    private val iterations: Int = PinHasher.DEFAULT_ITERATIONS,
    private val sessionMs: Long = 5 * 60_000L,
) {
    private var unlockedUntil = 0L

    val isPinSet: Boolean get() = storage.loadVerifier() != null

    /** True when a protected action needs the PIN: a PIN exists and the session is not active. */
    fun requiresPin(): Boolean = isPinSet && clock() >= unlockedUntil

    fun lock() { unlockedUntil = 0L }

    /** Extends an active session on use (inactivity lock). */
    fun touch() { if (clock() < unlockedUntil) unlockedUntil = clock() + sessionMs }

    fun verify(pin: String): PinResult {
        val verifier = storage.loadVerifier() ?: return PinResult.NotSet
        var limiter = storage.loadLimiter()
        val now = clock()
        val locked = AttemptLimiter.remainingLockMs(limiter, now)
        if (locked > 0) return PinResult.Locked(locked)
        if (PinHasher.verify(pin, verifier)) {
            storage.saveLimiter(LimiterState())
            unlockedUntil = now + sessionMs
            return PinResult.Success
        }
        limiter = AttemptLimiter.afterFailure(limiter, now)
        storage.saveLimiter(limiter)
        val remainingLock = AttemptLimiter.remainingLockMs(limiter, now)
        return if (remainingLock > 0) PinResult.Locked(remainingLock)
        else PinResult.Wrong((AttemptLimiter.FREE_ATTEMPTS - limiter.failures).coerceAtLeast(0))
    }

    /** Sets or changes the PIN. Caller must have authenticated first when a PIN already exists. */
    fun setPin(pin: String): Boolean {
        if (!PinPolicy.isValidFormat(pin)) return false
        storage.saveVerifier(PinHasher.create(pin, iterations))
        storage.saveLimiter(LimiterState())
        unlockedUntil = clock() + sessionMs
        return true
    }
}
