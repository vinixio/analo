package app.analo.domain.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountRulesTest {
    @Test fun `email validation accepts normal addresses and rejects malformed ones`() {
        assertTrue(AccountRules.isValidEmail("  Ana@Example.com "))
        listOf("", "ana", "ana@", "@x.com", "a@b", "a@@b.com", "a b@c.com", "a@.com", "a@b..com", "a@b.").forEach {
            assertFalse(AccountRules.isValidEmail(it), it)
        }
    }

    @Test fun `email is normalized to trimmed lowercase`() {
        assertEquals("ana@example.com", AccountRules.normalizeEmail("  Ana@Example.COM "))
    }

    @Test fun `sign up needs a valid email, a long enough password and the adult confirmation`() {
        assertEquals(AccountError.InvalidEmail, AccountRules.validateSignUp("x", "longenough1", true))
        assertEquals(AccountError.WeakPassword, AccountRules.validateSignUp("a@b.co", "short", true))
        assertEquals(AccountError.AdultConfirmationRequired, AccountRules.validateSignUp("a@b.co", "longenough1", false))
        assertNull(AccountRules.validateSignUp("a@b.co", "longenough1", true))
    }

    @Test fun `sign in does not enforce the sign up password policy`() {
        assertNull(AccountRules.validateSignIn("a@b.co", "x"))
        assertEquals(AccountError.WrongCredentials, AccountRules.validateSignIn("a@b.co", ""))
    }
}
