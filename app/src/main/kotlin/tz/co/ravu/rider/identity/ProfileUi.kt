package tz.co.ravu.rider.identity

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tz.co.ravu.rider.R
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons
import kotlinx.coroutines.delay

@Composable
private fun Avatar(bytes: ByteArray?) {
    val bitmap = remember(bytes) {
        bytes?.let {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
            BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    Box(Modifier.size(76.dp).background(C.Pale, CircleShape), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap = bitmap.asImageBitmap(), contentDescription = stringResource(R.string.profile_photo),
            modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else Icon(RavuIcons.Person, null, tint = C.Blue, modifier = Modifier.size(32.dp))
    }
}

@Composable
internal fun AccountPanel(state: IdentityState, model: IdentityViewModel) {
    val profile = state.profile ?: return
    var editing by remember(profile.id) { mutableStateOf(false) }
    var contactChannel by remember(profile.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(state.notice, state.contact) {
        if (state.notice == IdentityNotice.Saved && state.contact == null) contactChannel = null
    }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(model::uploadPhoto) }
    Text(stringResource(if (editing) R.string.profile_edit else R.string.account), style = T.ScreenTitle, color = C.Ink)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Avatar(state.photo)
        Column(Modifier.weight(1f)) {
            Text(profile.name, style = T.Emphasis, color = C.Ink)
            Text(stringResource(R.string.profile_rider), style = T.Supporting, color = C.Muted)
        }
        TextButton(onClick = { editing = !editing }, enabled = !state.busy) { Text(stringResource(if (editing) R.string.profile_cancel else R.string.profile_edit)) }
    }
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    IdentityNoticeView(state.error, state.notice)
    if (editing) {
        EditProfileFields(profile, state.busy, model::save, model::saveAccessibility)
        TextButton(onClick = { picker.launch("image/*") }, enabled = !state.busy) { Text(stringResource(R.string.profile_photo)) }
        Text(stringResource(R.string.profile_photo_limit), style = T.Supporting, color = C.Muted)
        if (profile.hasPhoto) TextButton(onClick = { confirmRemove = true }, enabled = !state.busy) { Text(stringResource(R.string.profile_remove_photo)) }
    }
    ContactRow(stringResource(R.string.auth_phone), profile.phone, profile.phoneVerified, R.string.profile_change_phone, !state.busy) { contactChannel = "phone" }
    ContactRow(stringResource(R.string.profile_new_email), profile.email ?: stringResource(R.string.profile_no_email),
        profile.emailVerified, R.string.profile_change_email, !state.busy) { contactChannel = "email" }
    IdentityButton(R.string.profile_signout, !state.busy) { confirmLogout = true }

    contactChannel?.let { channel ->
        ContactDialog(channel, state, model, onClose = { model.cancelContact(); contactChannel = null })
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text(stringResource(R.string.profile_confirm_signout)) },
        confirmButton = { TextButton(onClick = { confirmLogout = false; model.signOut() }) { Text(stringResource(R.string.profile_signout)) } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.profile_cancel)) } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(stringResource(R.string.profile_remove_photo)) },
        confirmButton = { TextButton(onClick = { confirmRemove = false; model.removePhoto() }) { Text(stringResource(R.string.profile_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.profile_cancel)) } },
    )
}

@Composable
private fun ContactRow(label: String, value: String, verified: Boolean, action: Int, enabled: Boolean, change: () -> Unit) {
    Surface(color = C.Surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = T.Label, color = C.Ink)
            Text(value, style = T.Body, color = C.Ink)
            Text(stringResource(if (verified) R.string.profile_verified else R.string.profile_unverified),
                style = T.Supporting, color = if (verified) C.Success else C.Muted)
            TextButton(onClick = change, enabled = enabled) { Text(stringResource(action)) }
        }
    }
}

@Composable
internal fun EditProfileFields(profile: RiderProfile, busy: Boolean,
                               save: (String, String, Boolean, Boolean) -> Unit, saveNotes: (String) -> Unit) {
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    var locale by remember(profile.locale) { mutableStateOf(profile.locale) }
    var marketing by remember(profile.marketingConsent) { mutableStateOf(profile.marketingConsent) }
    var whatsapp by remember(profile.whatsappOptIn) { mutableStateOf(profile.whatsappOptIn) }
    var notes by remember(profile.accessibilityNotes) { mutableStateOf(profile.accessibilityNotes) }
    OutlinedTextField(name, { if (it.length <= 120) name = it }, label = { Text(stringResource(R.string.auth_name)) },
        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.profile_language), style = T.Label)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(locale == "en", { locale = "en" }, label = { Text("English") }, enabled = !busy)
        FilterChip(locale == "sw", { locale = "sw" }, label = { Text("Kiswahili") }, enabled = !busy)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(R.string.profile_marketing), Modifier.weight(1f), style = T.Supporting)
        Switch(checked = marketing, onCheckedChange = { marketing = it }, enabled = !busy)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(R.string.profile_whatsapp), Modifier.weight(1f), style = T.Supporting)
        Switch(checked = whatsapp, onCheckedChange = { whatsapp = it }, enabled = !busy)
    }
    IdentityButton(R.string.profile_save, !busy && name.isNotBlank()) { save(name, locale, marketing, whatsapp) }
    OutlinedTextField(notes, { if (it.length <= 2000) notes = it }, label = { Text(stringResource(R.string.profile_accessibility)) },
        enabled = !busy, minLines = 3, modifier = Modifier.fillMaxWidth())
    OutlinedButton(onClick = { saveNotes(notes) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.profile_save_notes)) }
}

@Composable
private fun ContactDialog(channel: String, state: IdentityState, model: IdentityViewModel, onClose: () -> Unit) {
    var target by remember(channel) { mutableStateOf("") }
    val flow = state.contact
    var code by remember(flow?.code?.id) { mutableStateOf("") }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(flow?.code?.id) { while (true) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    val isPhone = channel == "phone"
    val title = if (isPhone) R.string.profile_change_phone else R.string.profile_change_email
    AlertDialog(onDismissRequest = { if (!state.busy) onClose() },
        title = { Text(stringResource(title), style = T.Title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.profile_contact_note), style = T.Supporting)
                if (flow == null) {
                    OutlinedTextField(target, { if (it.length <= 254) target = it }, label = { Text(stringResource(if (isPhone) R.string.profile_new_phone else R.string.profile_new_email)) },
                        singleLine = true, enabled = !state.busy, keyboardOptions = KeyboardOptions(keyboardType = if (isPhone) KeyboardType.Phone else KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth())
                } else {
                    Text(stringResource(if (flow.step == ContactStep.CurrentPhone) R.string.profile_current_proof else R.string.profile_target_proof), style = T.Label)
                    CodeField(code, { code = it }, !state.busy && !flow.code.expired(now))
                    if (flow.code.expired(now)) Text(stringResource(R.string.auth_expired), color = C.Error)
                    TextButton(onClick = { code = ""; model.resendContact() }, enabled = !state.busy && now >= maxOf(flow.code.resendAt, state.retryAt)) { Text(stringResource(R.string.auth_resend)) }
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                IdentityNoticeView(state.error, state.notice)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (flow == null) model.changeContact(channel, target)
                else { val entered = code; code = ""; model.confirmContact(entered) }
            }, enabled = !state.busy && now >= state.retryAt && if (flow == null) target.isNotBlank() else code.length == 6 && !flow.code.expired(now)) {
                Text(stringResource(if (flow == null) R.string.auth_send else R.string.profile_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !state.busy) { Text(stringResource(R.string.profile_cancel)) } },
    )
}
