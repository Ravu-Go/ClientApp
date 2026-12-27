package tz.co.ravu.rider.identity

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import tz.co.ravu.rider.riderPageMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import tz.co.ravu.rider.designsystem.RavuIcons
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
        Text(stringResource(label), style = T.Label.copy(fontSize = 16.sp, lineHeight = 20.sp), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun IdentityPage(@StringRes header: Int, back: (() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    RavuTheme {
        Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(top = 16.dp)) {
                FigmaHeader(header, back)
                Column(Modifier.fillMaxWidth().weight(1f).riderPageMotion(header).verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp)) { body() }
            }
        }
    }
}

@Composable
internal fun FigmaHeader(@StringRes header: Int, back: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(RavuIcons.ArrowBack, stringResource(R.string.auth_back), tint = C.Ink)
            }
        }
        Text(stringResource(header), style = T.Emphasis.copy(fontSize = 18.sp, lineHeight = 22.sp), color = C.Ink)
    }
}

@Composable
internal fun FigmaBadge(@StringRes label: Int) {
    Surface(color = C.Pale, shape = RoundedCornerShape(20.dp)) {
        Text(stringResource(label), modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = T.Tag.copy(fontSize = 11.sp, lineHeight = 14.sp), color = C.Blue)
    }
}

@Composable
internal fun FigmaField(label: Int, value: String, onValue: (String) -> Unit, enabled: Boolean, keyboard: KeyboardType = KeyboardType.Text) {
    val fieldLabel = stringResource(label)
    Text(fieldLabel, style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink)
    Spacer(Modifier.height(10.dp))
    BasicTextField(value, onValue, enabled = enabled, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = T.Supporting.copy(fontSize = 16.sp, lineHeight = 20.sp, color = C.Ink),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
        decorationBox = { field ->
            Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, C.Line), color = C.White) {
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) { field() }
            }
        })
}

@Composable
internal fun PhoneContent(state: IdentityState, now: Long, onSend: (LoginDraft) -> Unit, onBack: (() -> Unit)? = null) {
    val draft = state.draft
    var phone by remember(draft.phone) { mutableStateOf(draft.phone.removePrefix("+255")) }
    var registration by remember(draft.registration) { mutableStateOf(draft.registration) }
    var name by remember(draft.name) { mutableStateOf(draft.name) }
    var email by remember(draft.email) { mutableStateOf(draft.email) }
    val locale = if (LocalConfiguration.current.locales[0].language == "sw") "sw" else "en"
    IdentityPage(R.string.auth_welcome, onBack) {
        Spacer(Modifier.height(12.dp))
        FigmaBadge(R.string.auth_ride_together)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.auth_title), style = T.Heading.copy(lineHeight = 40.sp), color = C.Ink)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.auth_subtitle), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 20.sp), color = C.Muted)
        Spacer(Modifier.height(30.dp))
        if (registration) {
            FigmaField(R.string.auth_name, name, { if (it.length <= 120) name = it }, !state.busy)
            Spacer(Modifier.height(16.dp))
        }
        Text(stringResource(R.string.auth_phone), style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink)
        Spacer(Modifier.height(12.dp))
        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, C.Line), color = C.White) {
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                Text("+255", style = T.Label.copy(fontSize = 16.sp))
                Icon(RavuIcons.Chevron, null, tint = C.Muted, modifier = Modifier.size(12.dp))
                Box(Modifier.height(34.dp).width(1.dp).background(C.Line))
                val phoneLabel = stringResource(R.string.auth_phone)
                BasicTextField(phone, { if (it.length <= 22) phone = it }, enabled = !state.busy,
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    textStyle = T.Supporting.copy(fontSize = 16.sp, lineHeight = 20.sp, color = C.Ink),
                    modifier = Modifier.weight(1f).semantics { contentDescription = phoneLabel },
                    decorationBox = { field -> Box {
                        if (phone.isEmpty()) Text("712 345 678", style = T.Supporting.copy(fontSize = 16.sp), color = C.Muted)
                        field()
                    } })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.auth_sms), style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 16.sp), color = C.Muted)
        if (registration) {
            Spacer(Modifier.height(16.dp))
            FigmaField(R.string.auth_email, email, { if (it.length <= 254) email = it }, !state.busy, KeyboardType.Email)
        }
        IdentityNoticeView(state.error, state.notice)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Spacer(Modifier.height(28.dp))
        IdentityButton(R.string.auth_send, !state.busy && now >= state.retryAt && normalizePhone(phone) != null && (!registration || name.isNotBlank())) {
            onSend(LoginDraft(phone, registration, name, email, locale))
        }
        if (now < state.retryAt) Text(stringResource(R.string.auth_resend_in, ((state.retryAt-now+999)/1000).toInt()), style = T.Supporting)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            HorizontalDivider(Modifier.weight(1f), color = C.Line)
            Text(stringResource(R.string.auth_or_continue), style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 16.sp), color = C.Muted)
            HorizontalDivider(Modifier.weight(1f), color = C.Line)
        }
        Spacer(Modifier.height(20.dp))
        SocialButton(R.string.auth_social_google, RavuIcons.Google)
        Spacer(Modifier.height(12.dp))
        SocialButton(R.string.auth_social_apple, RavuIcons.Apple)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { registration = !registration }, enabled = !state.busy) {
                Text(stringResource(if (registration) R.string.auth_login else R.string.auth_register), color = C.Blue, style = T.Label.copy(fontSize = 14.sp))
            }
        }
        Text(stringResource(R.string.auth_social_unavailable), style = T.Supporting.copy(fontSize = 11.sp, lineHeight = 15.sp), color = C.Muted, modifier = Modifier.align(Alignment.CenterHorizontally))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }) { Text("EN") }
            TextButton(onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("sw")) }) { Text("SW") }
        }
    }
}

@Composable
private fun SocialButton(label: Int, icon: ImageVector) {
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, C.Line), color = C.White,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).semantics { disabled() }) {
        Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = C.Muted, modifier = Modifier.align(Alignment.CenterStart).size(20.dp))
            Text(stringResource(label), color = C.Muted, style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp))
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
                        Surface(Modifier.weight(1f).heightIn(min = 62.dp), shape = RoundedCornerShape(12.dp),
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
    IdentityPage(R.string.auth_verify_title, back) {
        Spacer(Modifier.height(12.dp))
        FigmaBadge(R.string.auth_verify_badge)
        Spacer(Modifier.height(30.dp))
        Box(Modifier.size(74.dp).background(C.Pale, CircleShape), contentAlignment = Alignment.Center) {
            Icon(RavuIcons.Phone, null, tint = C.Blue, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.auth_check_phone), style = T.ScreenTitle.copy(fontSize = 28.sp, lineHeight = 34.sp), color = C.Ink)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.auth_enter_code), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Muted)
        Text("+255 ••• ••• " + state.draft.phone.takeLast(3), style = T.Label.copy(fontSize = 16.sp, lineHeight = 20.sp), color = C.Ink)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = back, enabled = !state.busy, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.auth_edit_phone), style = T.Label.copy(fontSize = 14.sp), color = C.Blue)
        }
        Spacer(Modifier.height(16.dp))
        CodeField(code, { code = it }, !state.busy && remaining > 0)
        Spacer(Modifier.height(14.dp))
        if (state.error == IdentityError.Invalid || remaining == 0L) {
            Surface(color = C.Error.copy(alpha = .08f), shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.auth_otp_invalid), style = T.Supporting.copy(fontSize = 13.sp, lineHeight = 18.sp), color = C.Error,
                    modifier = Modifier.fillMaxWidth().padding(14.dp))
            }
        } else {
            Text(stringResource(R.string.auth_private), style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 16.sp), color = C.Muted)
        }
        Spacer(Modifier.height(36.dp))
        Text(stringResource(R.string.auth_didnt_receive), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Muted)
        TextButton(onClick = { code = ""; resend() }, enabled = !state.busy && wait == 0L, contentPadding = PaddingValues(0.dp)) {
            Text(if (wait > 0) stringResource(R.string.auth_resend_in, wait.toInt()) else stringResource(R.string.auth_resend),
                style = T.Label.copy(fontSize = 14.sp))
        }
        Text(if (remaining > 0) stringResource(R.string.auth_expires, remaining.toInt()) else stringResource(R.string.auth_expired),
            style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 16.sp), color = if (remaining > 0) C.Muted else C.Error)
        if (state.error != IdentityError.Invalid) IdentityNoticeView(state.error, state.notice)
        Spacer(Modifier.height(32.dp))
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        IdentityButton(R.string.auth_verify, !state.busy && now >= state.retryAt && code.length == 6 && remaining > 0) { val entered = code; code = ""; verify(entered) }
        TextButton(onClick = back, enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.auth_back), style = T.Label.copy(fontSize = 14.sp), color = C.Blue)
        }
    }
}
