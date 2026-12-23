package app.analo.android.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.analo.android.R
import app.analo.android.data.AccountState
import app.analo.android.data.SyncFailure
import app.analo.android.data.SyncStatus
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.AnaloTextField
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.account.AccountError

@Composable
private fun errorText(error: AccountError): String = stringResource(
    when (error) {
        AccountError.InvalidEmail -> R.string.account_err_email
        AccountError.WeakPassword -> R.string.account_err_weak
        AccountError.EmailInUse -> R.string.account_err_in_use
        AccountError.WrongCredentials -> R.string.account_err_credentials
        AccountError.TooManyAttempts -> R.string.account_err_many
        AccountError.AdultConfirmationRequired -> R.string.account_err_adult
        AccountError.Network -> R.string.account_err_network
        AccountError.NotConfigured -> R.string.account_err_not_configured
        AccountError.RemoteDataNotDeleted -> R.string.account_err_purge
        AccountError.Unknown -> R.string.account_err_unknown
    },
)

/**
 * Optional cloud account: create an account or sign in. Nothing here changes local profiles, the admin PIN or parental
 * rules, and the app is fully usable without an account. Passwords are held only in this composition.
 */
@Composable
fun AccountScreen(viewModel: AccountViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(account) { runCatching { first.requestFocus() } }

    Column(
        modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(stringResource(R.string.account_title), style = AnaloTheme.typography.screenTitle)
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val a = account) {
                    AccountState.NotConfigured -> {
                        BasicText(stringResource(R.string.account_not_configured), style = AnaloTheme.typography.bodySecondary)
                        AnaloButton(stringResource(R.string.action_back), onBack, Modifier.focusRequester(first))
                    }
                    is AccountState.SignedIn -> SignedIn(a.session.email, ui, viewModel, onBack, first)
                    AccountState.SignedOut -> SignedOut(ui, viewModel, onBack, first)
                }
            }
        }
    }
}

@Composable
private fun SignedOut(ui: AccountUi, vm: AccountViewModel, onBack: () -> Unit, first: FocusRequester) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var adult by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnaloButton(stringResource(R.string.account_sign_in), { vm.setSignUp(false) }, Modifier.focusRequester(first), selected = !ui.signUp)
        AnaloButton(stringResource(R.string.account_create), { vm.setSignUp(true) }, selected = ui.signUp)
    }
    BasicText(stringResource(if (ui.signUp) R.string.account_intro_create else R.string.account_intro_sign_in), style = AnaloTheme.typography.bodySecondary)
    AnaloTextField(stringResource(R.string.account_email), email, { email = it }, keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
    AnaloTextField(stringResource(R.string.account_password), password, { password = it }, secret = true)
    if (ui.signUp) {
        BasicText(stringResource(R.string.account_adult_text), style = AnaloTheme.typography.metadata)
        AnaloButton(stringResource(R.string.account_adult_confirm), { adult = !adult }, selected = adult)
        BasicText(stringResource(R.string.account_password_hint, app.analo.domain.account.AccountRules.MIN_PASSWORD_LENGTH), style = AnaloTheme.typography.metadata)
    }
    ui.notice?.takeIf { it == AccountNotice.ResetSent }?.let {
        BasicText(stringResource(R.string.account_reset_sent), style = AnaloTheme.typography.bodySecondary.copy(color = AnaloTheme.colors.success))
    }
    ErrorLine(ui.error)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnaloButton(
            stringResource(if (ui.signUp) R.string.account_create else R.string.account_sign_in),
            { vm.submit(email, password, adult) },
            enabled = !ui.busy,
        )
        if (!ui.signUp) AnaloButton(stringResource(R.string.account_forgot), { vm.sendReset(email) }, enabled = !ui.busy)
        AnaloButton(stringResource(R.string.action_back), onBack)
    }
    if (ui.busy) BasicText(stringResource(R.string.account_working), style = AnaloTheme.typography.metadata)
}

@Composable
private fun SignedIn(email: String, ui: AccountUi, vm: AccountViewModel, onBack: () -> Unit, first: FocusRequester) {
    BasicText(stringResource(R.string.account_signed_in_as, email), style = AnaloTheme.typography.sectionTitle)
    if (ui.notice == AccountNotice.AccountCreated) {
        BasicText(stringResource(R.string.account_created_notice), style = AnaloTheme.typography.bodySecondary.copy(color = AnaloTheme.colors.success))
    }
    BasicText(stringResource(R.string.account_local_note), style = AnaloTheme.typography.bodySecondary)
    BasicText(stringResource(R.string.sync_note), style = AnaloTheme.typography.metadata)
    val sync by vm.sync.collectAsStateWithLifecycle()
    BasicText(syncText(sync), style = AnaloTheme.typography.bodySecondary)
    ErrorLine(ui.error)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnaloButton(stringResource(R.string.sync_now), vm::syncSoon, Modifier.focusRequester(first), enabled = sync !is SyncStatus.Running)
        AnaloButton(stringResource(R.string.account_sign_out), vm::signOut)
        if ((sync as? SyncStatus.Failed)?.reason == SyncFailure.OtherAccountData) {
            AnaloButton(stringResource(R.string.sync_adopt), vm::adoptLocalData)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnaloButton(
            stringResource(if (ui.confirmDelete) R.string.account_delete_confirm else R.string.account_delete),
            vm::deleteAccount, enabled = !ui.busy,
        )
        AnaloButton(stringResource(R.string.action_back), onBack)
    }
    if (ui.confirmDelete) BasicText(stringResource(R.string.account_delete_warning), style = AnaloTheme.typography.bodySecondary.copy(color = AnaloTheme.colors.warning))
    if (ui.busy) BasicText(stringResource(R.string.account_working), style = AnaloTheme.typography.metadata)
}

/** Shown right above the action buttons so it is never pushed below the fold on a TV. */
@Composable
private fun ErrorLine(error: AccountError?) {
    if (error == null) return
    BasicText(errorText(error), style = AnaloTheme.typography.bodySecondary.copy(color = AnaloTheme.colors.error))
}

@Composable
private fun syncText(status: SyncStatus): String = when (status) {
    SyncStatus.Idle -> stringResource(R.string.sync_idle)
    SyncStatus.Running -> stringResource(R.string.sync_running)
    is SyncStatus.Done -> stringResource(
        R.string.sync_done,
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(status.at)),
        status.sent,
        status.received,
    )
    is SyncStatus.Failed -> stringResource(
        when (status.reason) {
            SyncFailure.Offline -> R.string.sync_failed_offline
            SyncFailure.SignedOut -> R.string.sync_failed_signed_out
            SyncFailure.Rejected -> R.string.sync_failed_rejected
            SyncFailure.Server -> R.string.sync_failed_server
            SyncFailure.NotConfigured -> R.string.sync_failed_not_configured
            SyncFailure.OtherAccountData -> R.string.sync_failed_other_account
        },
    )
}
