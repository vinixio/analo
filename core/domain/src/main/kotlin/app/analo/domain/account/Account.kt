package app.analo.domain.account

/** A signed-in cloud account. Holds no secret: tokens live only in the data layer. */
data class AccountSession(val uid: String, val email: String)

/** Why an account operation failed. Mapped to localized text in the UI; never carries server text or secrets. */
enum class AccountError {
    InvalidEmail,
    WeakPassword,
    EmailInUse,
    WrongCredentials,
    TooManyAttempts,
    AdultConfirmationRequired,
    Network,
    NotConfigured,
    RemoteDataNotDeleted,
    Unknown,
}

sealed interface AccountResult<out T> {
    data class Ok<T>(val value: T) : AccountResult<T>
    data class Failed(val error: AccountError) : AccountResult<Nothing>
}

/**
 * Client-side checks, applied before any network call. The server remains the authority.
 * An account must be opened by a responsible adult (docs/ACCOUNTS_AND_SYNC.md section 7), so sign-up needs that confirmation.
 */
object AccountRules {
    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_PASSWORD_LENGTH = 128

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        val e = normalizeEmail(raw)
        if (e.length > 254 || e.any { it.isWhitespace() }) return false
        val at = e.indexOf('@')
        if (at <= 0 || at != e.lastIndexOf('@')) return false
        val domain = e.substring(at + 1)
        return domain.contains('.') && !domain.startsWith('.') && !domain.endsWith('.') && !domain.contains("..")
    }

    fun validateSignIn(email: String, password: String): AccountError? = when {
        !isValidEmail(email) -> AccountError.InvalidEmail
        password.isEmpty() -> AccountError.WrongCredentials
        else -> null
    }

    fun validateSignUp(email: String, password: String, adultConfirmed: Boolean): AccountError? = when {
        !isValidEmail(email) -> AccountError.InvalidEmail
        password.length < MIN_PASSWORD_LENGTH || password.length > MAX_PASSWORD_LENGTH -> AccountError.WeakPassword
        !adultConfirmed -> AccountError.AdultConfirmationRequired
        else -> null
    }
}
