package tz.co.ravu.rider.identity

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tz.co.ravu.rider.R
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuTheme

@Composable
internal fun IdentityNoticeView(error: IdentityError?, notice: IdentityNotice?) {
    val message = when (error) {
        IdentityError.Network -> R.string.auth_network
        IdentityError.Invalid -> R.string.auth_invalid
        IdentityError.Forbidden -> R.string.auth_forbidden
        IdentityError.RateLimited -> R.string.auth_rate_limit
        IdentityError.Unauthorized, IdentityError.SessionLost -> R.string.auth_session_lost
        IdentityError.Storage -> R.string.auth_storage
        IdentityError.Unconfigured -> R.string.config_missing
        IdentityError.BadResponse, IdentityError.Unavailable -> R.string.auth_unavailable
        null -> when (notice) {
            IdentityNotice.SignedOut -> R.string.auth_logout_success
            IdentityNotice.LocalSignOut -> R.string.auth_local_logout
            IdentityNotice.ContactChanged -> R.string.auth_contact_changed
            IdentityNotice.Saved -> R.string.profile_saved
            null -> null
        }
    }
    message?.let { Text(stringResource(it), color = if (error != null) C.Error else C.Ink, style = T.Supporting) }
}

@Composable
internal fun IdentityButton(@StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Navy),
        contentPadding = PaddingValues(16.dp)) {
        Text(stringResource(label), style = T.Label, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun IdentityPage(@StringRes header: Int, body: @Composable ColumnScope.() -> Unit) {
    RavuTheme {
        Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(header), style = T.Emphasis, color = C.Navy, modifier = Modifier.weight(1f))
                    TextButton(onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }) { Text("EN") }
                    TextButton(onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("sw")) }) { Text("SW") }
                }
                body()
            }
        }
    }
}

@Composable
internal fun PhoneContent(state: IdentityState, now: Long, onSend: (LoginDraft) -> Unit) {
    val draft = state.draft
    var phone by remember(draft.phone) { mutableStateOf(draft.phone.removePrefix("+255")) }
    var registration by remember(draft.registration) { mutableStateOf(draft.registration) }
    var name by remember(draft.name) { mutableStateOf(draft.name) }
    var email by remember(draft.email) { mutableStateOf(draft.email) }
    val locale = if (LocalConfiguration.current.locales[0].language == "sw") "sw" else "en"
    IdentityPage(R.string.auth_welcome) {
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.auth_title), style = T.Heading, color = C.Ink)
        Text(stringResource(R.string.auth_subtitle), style = T.Supporting, color = C.Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !registration, onClick = { registration = false }, enabled = !state.busy,
                label = { Text(stringResource(R.string.auth_login), style = T.Label) })
            FilterChip(selected = registration, onClick = { registration = true }, enabled = !state.busy,
                label = { Text(stringResource(R.string.auth_register), style = T.Label) })
        }
        if (registration) {
            OutlinedTextField(name, { if (it.length <= 120) name = it }, label = { Text(stringResource(R.string.auth_name)) },
                singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(phone, { if (it.length <= 22) phone = it }, label = { Text(stringResource(R.string.auth_phone)) },
            prefix = { Text("+255 ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            shape = RoundedCornerShape(12.dp), singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        if (registration) {
            OutlinedTextField(email, { if (it.length <= 254) email = it }, label = { Text(stringResource(R.string.auth_email)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true,
                enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        }
        Text(stringResource(R.string.auth_sms), style = T.Supporting, color = C.Muted)
        IdentityNoticeView(state.error, state.notice)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        IdentityButton(R.string.auth_send, !state.busy && now >= state.retryAt && normalizePhone(phone) != null && (!registration || name.isNotBlank())) {
            onSend(LoginDraft(phone, registration, name, email, locale))
        }
        if (now < state.retryAt) Text(stringResource(R.string.auth_resend_in, ((state.retryAt-now+999)/1000).toInt()), style = T.Supporting)
        HorizontalDivider(color = C.Line)
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.auth_social_google), textAlign = TextAlign.Center)
        }
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.auth_social_apple), textAlign = TextAlign.Center)
        }
    }
}

/** One masked, paste-friendly input rendered as the six Figma slots. */
@Composable
internal fun CodeField(code: String, onChange: (String) -> Unit, enabled: Boolean = true) {
    val description = stringResource(R.string.auth_otp)
    BasicTextField(value = code, onValueChange = { onChange(it.filter { c -> c in '0'..'9' }.take(6)) },
        enabled = enabled, singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        decorationBox = { field ->
            Box {
                Box(Modifier.alpha(0f)) { field() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(6) { index ->
                        Surface(Modifier.weight(1f).heightIn(min = 56.dp), shape = RoundedCornerShape(12.dp),
                            color = C.White, border = BorderStroke(if (index == code.length) 2.dp else 1.dp,
                                if (index == code.length) C.Blue else C.Line)) {
                            Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Text(if (index < code.length) "•" else "–", style = T.Title, color = C.Ink)
                            }
                        }
                    }
                }
            }
        })
}

@Composable
internal fun OtpContent(state: IdentityState, now: Long, verify: (String) -> Unit, resend: () -> Unit, back: () -> Unit) {
    val challenge = state.pending ?: return
    var code by remember(challenge.id) { mutableStateOf("") }
    val remaining = ((challenge.expiresAt - now + 999) / 1000).coerceAtLeast(0)
    val wait = ((maxOf(challenge.resendAt, state.retryAt) - now + 999) / 1000).coerceAtLeast(0)
    IdentityPage(R.string.auth_verify_title) {
        Spacer(Modifier.height(28.dp))
        Text(stringResource(R.string.auth_check_phone), style = T.Heading, color = C.Ink)
        Text(stringResource(R.string.auth_otp_sent, "+255 ••• •• " + state.draft.phone.takeLast(3)), style = T.Supporting)
        TextButton(onClick = back, enabled = !state.busy) { Text(stringResource(R.string.auth_edit_phone)) }
        CodeField(code, { code = it }, !state.busy && remaining > 0)
        Text(stringResource(R.string.auth_private), style = T.Supporting, color = C.Muted)
        Text(if (remaining > 0) stringResource(R.string.auth_expires, remaining.toInt()) else stringResource(R.string.auth_expired),
            style = T.Supporting, color = if (remaining > 0) C.Muted else C.Error)
        TextButton(onClick = { code = ""; resend() }, enabled = !state.busy && wait == 0L) {
            Text(if (wait > 0) stringResource(R.string.auth_resend_in, wait.toInt()) else stringResource(R.string.auth_resend))
        }
        IdentityNoticeView(state.error, state.notice)
        Spacer(Modifier.height(24.dp))
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        IdentityButton(R.string.auth_verify, !state.busy && now >= state.retryAt && code.length == 6 && remaining > 0) { val entered = code; code = ""; verify(entered) }
        TextButton(onClick = back, enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.auth_back)) }
    }
}
