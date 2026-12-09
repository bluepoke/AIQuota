package eu.schicht8.aiquota

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.AppSettings
import eu.schicht8.aiquota.core.DailyUsageRecord
import eu.schicht8.aiquota.core.UsageHistoryRecord
import eu.schicht8.aiquota.core.LoopbackListener
import eu.schicht8.aiquota.core.OAuthConfig
import eu.schicht8.aiquota.update.UpdateUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.minutes

/** A login waiting for the browser. [linkReady]: its link exists and can be copied;
 * [copies] counts how often it was copied (each copy shows a snackbar). [id] tells two logins
 * for the same account apart. */
data class LoginInProgress(val targetKey: String?, val id: Long, val linkReady: Boolean = false, val copies: Int = 0)

/** A screen of the app; the overview is the start. */
sealed interface Screen {
    /** The account the screen is about, if any. */
    val accountKey: String? get() = null

    data object Overview : Screen
    data class Details(override val accountKey: String) : Screen
    data class Heatmap(override val accountKey: String) : Screen
    data object Settings : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val graph = (application as AiQuotaApplication).graph
    private val monitor = graph.monitor

    val accounts: StateFlow<List<AccountState>> = monitor.states
    val settings: StateFlow<AppSettings> = graph.settings

    private val _screens = MutableStateFlow<List<Screen>>(listOf(Screen.Overview))
    /** The way back: the current screen last. */
    val screens: StateFlow<List<Screen>> = _screens.asStateFlow()

    /** App updates (#24): what Settings shows, and whether it shows the section at all. */
    val updates: StateFlow<UpdateUi> = graph.updater.state
    val updatesOffered: Boolean get() = graph.updater.isOffered

    private val _focusUpdates = MutableStateFlow(false)
    /** Settings scrolls to the update section once - opened from an update notification. */
    val focusUpdates: StateFlow<Boolean> = _focusUpdates.asStateFlow()

    /** Asked for the notification permission once this run. */
    var notificationPermissionAsked = false

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _login = MutableStateFlow<LoginInProgress?>(null)
    val login: StateFlow<LoginInProgress?> = _login.asStateFlow()
    private var loginJob: Job? = null
    private var loginCount = 0L
    /** The consent page of the login with this id, for "Copy link". */
    private var loginUrl: Pair<Long, String>? = null

    private val _messages = Channel<String>(Channel.BUFFERED)
    /** One-off messages for a snackbar: where a login went, why it failed. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val _openUrls = Channel<String>(Channel.BUFFERED)
    /** URLs for the activity to open in a Custom Tab. */
    val openUrls: Flow<String> = _openUrls.receiveAsFlow()

    private fun strings() = graph.strings()

    /** A storage failure (disk full, Keystore unavailable) in a background step is shown,
     * not a crash. */
    private val showFailure = CoroutineExceptionHandler { _, error ->
        _messages.trySend(error.message ?: error.javaClass.simpleName)
    }

    /** Called periodically while the app is in front: fetches the accounts that are due. */
    fun fetchDue() {
        viewModelScope.launch(Dispatchers.IO + showFailure) { monitor.fetchDue() }
    }

    /** Pull to refresh. */
    fun refresh() {
        viewModelScope.launch(Dispatchers.IO + showFailure) {
            _isRefreshing.value = true
            try {
                monitor.refreshAll()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /**
     * Logs in - a new account ([targetKey] null) or again for a saved one: opens claude.ai's
     * consent page in a Custom Tab (or copies its link, for a private tab), waits up to 5
     * minutes for the redirect to the loopback listener, and stores the tokens with the
     * account they belong to.
     */
    fun startLogin(targetKey: String?, copyLink: Boolean) {
        if (_login.value != null) return
        val login = LoginInProgress(targetKey, ++loginCount)
        _login.value = login
        loginJob = viewModelScope.launch {
            val strings = strings()
            try {
                withContext(Dispatchers.IO) { LoopbackListener.bindFirstAvailable() }.use { listener ->
                    val request = graph.oauth.beginLogin(OAuthConfig.redirectUri(listener.port))
                    loginUrl = login.id to request.authorizeUrl
                    _login.update { if (it?.id == login.id) it.copy(linkReady = true) else it }
                    if (copyLink) copyLoginLink() else _openUrls.send(request.authorizeUrl)

                    val redirect = withTimeout(5.minutes) { listener.waitForRedirect(strings, RETURN_URL) }
                    val tokens = withContext(Dispatchers.IO) { graph.oauth.completeLogin(request, redirect) }
                    val info = withContext(Dispatchers.IO) { graph.usageApi.fetchAccountWithToken(tokens.accessToken) }
                    val message = withContext(Dispatchers.IO) { monitor.addLogin(targetKey, tokens, info) }
                    message?.let { _messages.send(strings.loginMessage(it)) }
                }
                endLogin(login)
                withContext(Dispatchers.IO) { monitor.fetchDue() }
            } catch (e: TimeoutCancellationException) {
                _messages.send(strings.loginError(e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(strings.loginError(e))
            } finally {
                endLogin(login)
            }
        }
    }

    /** Ends [login] only - not a newer one started after it was cancelled. */
    private fun endLogin(login: LoginInProgress) {
        _login.update { if (it?.id == login.id) null else it }
    }

    fun cancelLogin() {
        loginJob?.cancel()
        _login.value = null
    }

    /** "Copy link" on the login banner: the consent page to open in a browser of one's choice. */
    fun copyLoginLink() {
        val current = _login.value ?: return
        val (id, url) = loginUrl ?: return
        if (id != current.id) return
        copyToClipboard(url)
        _login.update { if (it?.id == id) it.copy(copies = it.copies + 1) else it }
    }

    fun rename(key: String, shortName: String) {
        viewModelScope.launch(Dispatchers.IO + showFailure) { monitor.rename(key, shortName) }
    }

    fun remove(key: String) {
        _screens.update { list -> list.filter { it.accountKey != key } }
        viewModelScope.launch(Dispatchers.IO + showFailure) {
            monitor.remove(key)
            graph.notifier.cancelAccount(key)
        }
    }

    /** Moves the account up (-1) or down (1) in the list. */
    fun move(key: String, by: Int) {
        viewModelScope.launch(Dispatchers.IO + showFailure) { monitor.move(key, by) }
    }

    fun updateSettings(change: (AppSettings) -> AppSettings) {
        viewModelScope.launch(Dispatchers.IO + showFailure) { graph.updateSettings(change) }
    }

    fun checkForUpdates() {
        viewModelScope.launch(Dispatchers.IO + showFailure) { graph.updater.check(userStarted = true) }
    }

    fun downloadUpdate() = graph.updater.download()

    fun cancelUpdateDownload() = graph.updater.cancelDownload()

    fun installUpdate() {
        viewModelScope.launch(Dispatchers.IO + showFailure) { graph.updater.install() }
    }

    fun dismissUpdate() {
        viewModelScope.launch(Dispatchers.IO + showFailure) { graph.updater.dismiss() }
    }

    /** Opens Settings at the update section - from an update notification. */
    fun openUpdates() {
        _screens.value = listOf(Screen.Overview, Screen.Settings)
        _focusUpdates.value = true
    }

    fun updatesFocused() {
        _focusUpdates.value = false
    }

    /** An account's raw history, for the 7-day chart (reads the file the first time). */
    suspend fun history(key: String): List<UsageHistoryRecord> = withContext(Dispatchers.IO) { monitor.history(key) }

    /** An account's per-day values, for the heatmap. */
    suspend fun dailyUsage(key: String): List<DailyUsageRecord> = withContext(Dispatchers.IO) { monitor.dailyUsage(key) }

    fun open(screen: Screen) {
        _screens.update { if (it.last() == screen) it else it + screen }
    }

    /** Opens an account's details - from a notification - on top of the overview. */
    fun openAccount(key: String) {
        if (accounts.value.any { it.account.key == key }) _screens.value = listOf(Screen.Overview, Screen.Details(key))
    }

    /** Returns false on the overview, where back leaves the app. */
    fun back(): Boolean {
        if (_screens.value.size <= 1) return false
        _screens.update { it.dropLast(1) }
        return true
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("AI Quota", text))
    }

    companion object {
        /** The "Back to AI Quota" link on the login result page; MainActivity handles it. */
        const val RETURN_URL = "aiquota://login-complete"
    }
}
