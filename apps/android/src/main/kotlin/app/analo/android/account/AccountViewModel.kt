package app.analo.android.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AccountNotice { ResetSent, AccountCreated }

/** Form state without any secret: email and password stay in the screen and are never kept here. */
data class AccountUi(
    val signUp: Boolean = false,
    val busy: Boolean = false,
    val error: AccountError? = null,
    val notice: AccountNotice? = null,
    val confirmDelete: Boolean = false,
)

class AccountViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.account
    val account = repo.state
    val sync = container.sync.status
    private val _ui = MutableStateFlow(AccountUi())
    val ui: StateFlow<AccountUi> = _ui

    fun setSignUp(value: Boolean) = _ui.update { it.copy(signUp = value, error = null, notice = null) }

    fun submit(email: String, password: String, adultConfirmed: Boolean) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val signUp = _ui.value.signUp
            val result = if (signUp) repo.signUp(email, password, adultConfirmed) else repo.signIn(email, password)
            if (result is AccountResult.Ok) syncSoon()
            _ui.update {
                when (result) {
                    is AccountResult.Ok -> it.copy(busy = false, notice = if (signUp) AccountNotice.AccountCreated else null)
                    is AccountResult.Failed -> it.copy(busy = false, error = result.error)
                }
            }
        }
    }

    fun sendReset(email: String) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val result = repo.sendPasswordReset(email)
            _ui.update {
                when (result) {
                    is AccountResult.Ok -> it.copy(busy = false, notice = AccountNotice.ResetSent)
                    is AccountResult.Failed -> it.copy(busy = false, error = result.error)
                }
            }
        }
    }

    /** Runs on the app scope so leaving the screen does not cancel it. */
    fun syncSoon() { container.scope.launch { container.sync.syncNow() } }

    /** The user chose to merge this device's data (which belongs to another account) into the signed-in account. */
    fun adoptLocalData() { container.scope.launch { container.sync.adoptLocalData() } }

    fun signOut() {
        repo.signOut()
        container.sync.forget()
        _ui.value = AccountUi()
    }

    /** First call asks for confirmation, second deletes the server account (irreversible). */
    fun deleteAccount() {
        if (_ui.value.busy) return
        if (!_ui.value.confirmDelete) { _ui.update { it.copy(confirmDelete = true) }; return }
        _ui.update { it.copy(busy = true, error = null, confirmDelete = false) }
        viewModelScope.launch {
            // Hold the sync lock so no run can recreate records between the purge and the account deletion.
            val result = container.sync.exclusive {
                repo.deleteAccount { c -> container.sync.purgeRemote(c.uid, c.idToken) }
            }
            if (result is AccountResult.Ok) container.sync.forget(accountDeleted = true)
            _ui.update {
                when (result) {
                    is AccountResult.Ok -> AccountUi()
                    is AccountResult.Failed -> it.copy(busy = false, error = result.error)
                }
            }
        }
    }
}
