package tz.co.ravu.rider

import android.os.Bundle
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.booking.BookingFlow
import tz.co.ravu.rider.trip.*
import tz.co.ravu.rider.account.*
import tz.co.ravu.rider.designsystem.RavuTheme
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RiderViewModel : ViewModel() {
    private val repository = HealthRepository(EndpointPolicy.baseUrl(BuildConfig.FLAVOR, BuildConfig.API_BASE_URL))
    private val _connection = MutableStateFlow(ConnectionStatus.Checking)
    val connection = _connection.asStateFlow()
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            _connection.value = ConnectionStatus.Checking
            _connection.value = repository.check()
        }
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val model: RiderViewModel = viewModel()
            val identity: IdentityViewModel = viewModel()
            val state by identity.state.collectAsStateWithLifecycle()
            val connection by model.connection.collectAsStateWithLifecycle()
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle, identity) {
                val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) identity.resume() }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
            LaunchedEffect(state.phase) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    if (state.phase == IdentityPhase.Ready) { delay(60_000); identity.checkExpiry() }
                    else delay(1000)
                }
            }
            val locale = LocalConfiguration.current.locales[0].language
            LaunchedEffect(state.profile?.locale) {
                state.profile?.locale?.let {
                    if (it != locale) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it))
                }
            }
            val context = LocalContext.current
            val onboarding = remember { context.getSharedPreferences("ravu_onboarding", MODE_PRIVATE) }
            var seen by rememberSaveable { mutableStateOf(onboarding.getBoolean("completed", false)) }
            var welcomePage by rememberSaveable { mutableIntStateOf(0) }
            val finishWelcome = {
                onboarding.edit().putBoolean("completed", true).apply()
                seen = true
            }
            when (state.phase) {
                IdentityPhase.Restoring -> IdentityPage(R.string.auth_welcome) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.auth_restoring))
                }
                IdentityPhase.Locked -> IdentityPage(R.string.auth_welcome) {
                    Text(stringResource(R.string.auth_locked))
                    IdentityNoticeView(state.error, state.notice)
                    IdentityButton(R.string.retry, !state.busy, identity::restore)
                    TextButton(onClick = identity::startOver, enabled = !state.busy) { Text(stringResource(R.string.auth_login)) }
                }
                IdentityPhase.Phone -> if (seen) PhoneContent(state, now, identity::sendCode, onBack = { welcomePage = 2; seen = false })
                    else OnboardingContent(welcomePage, { if (welcomePage < 2) welcomePage++ else finishWelcome() }, finishWelcome)
                IdentityPhase.Otp -> OtpContent(state, now, identity::verify, identity::resend, identity::editPhone)
                IdentityPhase.Ready -> key(state.profile?.id) {
                    var activeTripId by rememberSaveable { mutableStateOf<String?>(null) }
                    var historyReceipt by rememberSaveable { mutableStateOf(false) }
                    var accountPage by rememberSaveable { mutableStateOf<Int?>(null) }
                    val openTrip: (String) -> Unit = { historyReceipt = false; activeTripId = it; accountPage = null }
                    RavuTheme {
                        val id = activeTripId
                        if (id != null) TripFlow(id, identity.bookingRepository, identity::restore, historyReceipt) { activeTripId = null; historyReceipt = false }
                        else if (accountPage != null) AccountFeature(requireNotNull(accountPage), identity.bookingRepository, requireNotNull(state.profile), identity::restore, openTrip) { accountPage = null }
                        else RiderApp(connection, model::refresh, bookingContent = { entry, close -> BookingFlow(entry, identity.bookingRepository, identity::restore, close, openTrip) },
                            tripsContent = { TripHistory(identity.bookingRepository, identity::restore) { historyReceipt = true; activeTripId = it } }, openFeature = { accountPage = it }) { editing, setEditing, open -> AccountPanel(state, identity, editing, setEditing, open) }
                    }
                }
            }
        }
    }
}
