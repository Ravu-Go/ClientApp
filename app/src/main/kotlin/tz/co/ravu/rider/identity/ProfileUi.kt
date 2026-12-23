package tz.co.ravu.rider.identity

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import tz.co.ravu.rider.BrandCard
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
private fun Avatar(bytes: ByteArray?, size: Int = 64, initials: String? = null) {
    val bitmap = remember(bytes) {
        bytes?.let {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
            BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    Box(Modifier.size(size.dp).background(C.Pale, CircleShape), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap = bitmap.asImageBitmap(), contentDescription = stringResource(R.string.profile_photo),
            modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else if (initials != null) Text(initials, style = T.ScreenTitle, color = C.Blue)
        else Icon(RavuIcons.Person, null, tint = C.Blue, modifier = Modifier.size(32.dp))
    }
}

@Composable
internal fun AccountPanel(state: IdentityState, model: IdentityViewModel, editing: Boolean, setEditing: (Boolean) -> Unit, open: (Int) -> Unit) {
    val profile = state.profile ?: return
    var contactChannel by remember(profile.id) { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var preferences by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf<Int?>(null) }
    var saved by remember { mutableStateOf(false) }
    var savingName by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy, state.notice, state.contact) {
        if (!state.busy && state.notice == IdentityNotice.Saved && state.contact == null) {
            contactChannel = null
            if (savingName) saved = true
        }
        if (!state.busy) savingName = false
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(model::uploadPhoto) }
    if (editing) {
        if (saved) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FigmaHeader(R.string.profile_saved_title) { saved = false; setEditing(false) }
                Spacer(Modifier.height(90.dp))
                Box(Modifier.size(100.dp).background(C.Pale, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(RavuIcons.Check, null, tint = C.Blue, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.height(30.dp))
                Text(stringResource(R.string.profile_up_to_date), style = T.Title, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.profile_saved), style = T.Supporting, color = C.Muted)
                Spacer(Modifier.height(50.dp))
                Text(stringResource(R.string.profile_contact_note), style = T.Supporting, color = C.Muted)
                Spacer(Modifier.height(100.dp))
                IdentityButton(R.string.profile_back_account) { saved = false; setEditing(false) }
            }
        } else {
            FigmaHeader(R.string.profile_edit) { setEditing(false) }
            ProfileForm(profile, state.photo, state.busy, { picker.launch("image/*") },
                { contactChannel = "phone" }, { contactChannel = "email" },
                { name ->
                    savingName = true
                    model.save(name, profile.locale, profile.marketingConsent, profile.whatsappOptIn)
                })
            IdentityNoticeView(state.error, state.notice)
            if (profile.hasPhoto) TextButton(onClick = { confirmRemove = true }, enabled = !state.busy) { Text(stringResource(R.string.profile_remove_photo)) }
            TextButton(onClick = { preferences = true }, enabled = !state.busy) { Text(stringResource(R.string.profile_settings)) }
            TextButton(onClick = { confirmLogout = true }, enabled = !state.busy) { Text(stringResource(R.string.profile_signout)) }
        }
    } else {
        AccountOverview(profile, state.photo, { setEditing(true) }) { item ->
            when (item) {
                R.string.profile_edit -> setEditing(true)
                R.string.profile_settings -> preferences = true
                R.string.profile_saved_locations, R.string.notifications, R.string.profile_support, R.string.m6_referrals -> open(item)
                else -> unavailable = item
            }
        }
        IdentityNoticeView(state.error, state.notice)
    }
    if (preferences) AlertDialog(onDismissRequest = { preferences = false }, title = { Text(stringResource(R.string.profile_settings)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EditProfileFields(profile, state.busy, model::save, model::saveAccessibility)
            TextButton(onClick = { preferences = false; open(R.string.m5_close_account) }, enabled = !state.busy) { Text(stringResource(R.string.m5_close_account), color = C.Error) }
        } }, confirmButton = { TextButton(onClick = { preferences = false }) { Text(stringResource(R.string.close)) } })
    unavailable?.let { item -> AlertDialog(onDismissRequest = { unavailable = null }, title = { Text(stringResource(item)) },
        text = { Text(stringResource(R.string.pending)) }, confirmButton = { TextButton(onClick = { unavailable = null }) { Text(stringResource(R.string.close)) } }) }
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
internal fun AccountOverview(profile: RiderProfile, photo: ByteArray?, edit: () -> Unit, open: (Int) -> Unit) {
    Text(stringResource(R.string.account), style = T.ScreenTitle.copy(fontSize = 28.sp, lineHeight = 34.sp), color = C.Ink)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().clickable(onClick = edit).heightIn(min = 80.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Avatar(photo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(profile.name, style = T.Emphasis, color = C.Ink)
            Text(stringResource(R.string.profile_rider), style = T.Supporting.copy(fontSize = 13.sp, lineHeight = 16.sp), color = C.Muted)
        }
        Icon(RavuIcons.Chevron, null, tint = C.Muted, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.height(12.dp))
    BrandCard(Modifier.fillMaxWidth().heightIn(min = 121.dp)) {
        Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.profile_membership), color = C.Sky, style = T.Tag.copy(fontSize = 10.sp, lineHeight = 12.sp))
            Text(stringResource(R.string.profile_membership_title), color = C.White, style = T.Emphasis.copy(fontSize = 19.sp, lineHeight = 24.sp))
            Text(stringResource(R.string.profile_membership_body), color = C.White, style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
    Spacer(Modifier.height(6.dp))
    BrandCard(Modifier.fillMaxWidth().heightIn(min=108.dp).clickable { open(R.string.m6_referrals) }) {
        Column(Modifier.padding(19.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.m6_referrals),color=C.White,style=T.Title)
            Text(stringResource(R.string.m6_invite),color=C.White,style=T.Supporting)
        }
    }
    Spacer(Modifier.height(6.dp))
    val items = listOf(R.string.profile_saved_locations to RavuIcons.Bookmark, R.string.profile_safety to RavuIcons.Shield,
        R.string.notifications to RavuIcons.Bell, R.string.profile_support to RavuIcons.Help, R.string.profile_edit to RavuIcons.Person,
        R.string.profile_promotions to RavuIcons.Gift)
    Column {
        items.forEach { (label, icon) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable { open(label) }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Icon(icon, null, tint = C.Blue, modifier = Modifier.size(21.dp))
                Text(stringResource(label), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink, modifier = Modifier.weight(1f))
                Icon(RavuIcons.Chevron, null, tint = C.Muted, modifier = Modifier.size(15.dp))
            }
            if (label != R.string.profile_promotions) HorizontalDivider(Modifier.padding(start = 41.dp), color = C.Line)
        }
    }
}

@Composable
internal fun ProfileForm(profile: RiderProfile, photo: ByteArray?, busy: Boolean, changePhoto: () -> Unit, phone: () -> Unit,
                         email: () -> Unit, save: (String) -> Unit) {
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    val initials = profile.name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1).uppercase() }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        Box {
            Avatar(photo, 98, initials)
            if (!busy) Surface(onClick = changePhoto, color = C.Navy, shape = CircleShape,
                modifier = Modifier.size(32.dp).align(Alignment.BottomEnd)) {
                Box(contentAlignment = Alignment.Center) { Icon(RavuIcons.Camera, stringResource(R.string.profile_photo), tint = C.White, modifier = Modifier.size(18.dp)) }
            }
        }
        TextButton(onClick = changePhoto, enabled = !busy) {
            Text(stringResource(R.string.profile_photo), color = C.Blue, style = T.Label.copy(fontSize = 14.sp))
        }
    }
    Spacer(Modifier.height(24.dp))
    FigmaField(R.string.auth_name, name, { if (it.length <= 120) name = it }, !busy)
    Spacer(Modifier.height(20.dp))
    ContactField(R.string.auth_phone, profile.phone, busy, phone)
    Spacer(Modifier.height(20.dp))
    ContactField(R.string.profile_new_email, profile.email ?: stringResource(R.string.profile_no_email), busy, email)
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.profile_contact_verify), style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 22.sp), color = C.Muted)
    Text(stringResource(R.string.profile_contact_note), style = T.Supporting.copy(fontSize = 12.sp, lineHeight = 22.sp), color = C.Muted)
    Spacer(Modifier.height(54.dp))
    IdentityButton(R.string.profile_save, !busy && name.isNotBlank()) { save(name) }
}

@Composable
private fun ContactField(label: Int, value: String, busy: Boolean, change: () -> Unit) {
    Text(stringResource(label), style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink)
    Spacer(Modifier.height(10.dp))
    Surface(onClick = change, enabled = !busy, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, C.Line), color = C.White,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            Text(value, style = T.Supporting.copy(fontSize = 16.sp, lineHeight = 20.sp), color = C.Ink)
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
