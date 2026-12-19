package tz.co.ravu.rider.identity

import android.app.Application
import android.os.SystemClock
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tz.co.ravu.rider.BuildConfig
import tz.co.ravu.rider.EndpointPolicy

enum class IdentityPhase { Restoring, Phone, Otp, Ready, Locked }
enum class IdentityNotice { SignedOut, LocalSignOut, ContactChanged, Saved }
enum class ContactStep { CurrentPhone, NewContact }

data class PendingCode(val id: String, val expiresAt: Long, val resendAt: Long) {
    fun expired(now: Long = SystemClock.elapsedRealtime()) = now >= expiresAt
}
data class LoginDraft(val phone: String = "", val registration: Boolean = false,
                      val name: String = "", val email: String = "", val locale: String = "en")
data class ContactFlow(val channel: String, val target: String, val step: ContactStep, val code: PendingCode)

data class IdentityState(
    val phase: IdentityPhase = IdentityPhase.Restoring,
    val draft: LoginDraft = LoginDraft(),
    val pending: PendingCode? = null,
    val profile: RiderProfile? = null,
    val photo: ByteArray? = null,
    val contact: ContactFlow? = null,
    val busy: Boolean = false,
    val error: IdentityError? = null,
    val notice: IdentityNotice? = null,
    val retryAt: Long = 0,
)

class IdentityViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = IdentityRepository(
        RiderApi(EndpointPolicy.baseUrl(BuildConfig.FLAVOR, BuildConfig.API_BASE_URL)),
        EncryptedSessionStorage(application, BuildConfig.FLAVOR),
    )
    internal val bookingRepository: IdentityRepository get() = repo
    private val mutable = MutableStateFlow(IdentityState())
    val state = mutable.asStateFlow()
    private fun update(change: (IdentityState) -> IdentityState) { mutable.value = change(mutable.value) }
    init { restore() }

    private fun reset(notice: IdentityNotice? = null, error: IdentityError? = null, phone: String = "") {
        mutable.value = IdentityState(phase = IdentityPhase.Phone, draft = LoginDraft(phone), notice = notice, error = error)
    }
    private fun run(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try { action() }
            catch (error: IdentityException) {
                if (error.reason == IdentityError.SessionLost || error.reason == IdentityError.Storage) reset(error = error.reason)
                else update { it.copy(error = error.reason, retryAt = SystemClock.elapsedRealtime() + error.retryAfter * 1000) }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { update { it.copy(error = IdentityError.BadResponse) } }
            finally { update { it.copy(busy = false) } }
        }
    }

    fun restore() = run {
        update { it.copy(phase = IdentityPhase.Restoring, profile = null, photo = null, contact = null) }
        try {
            val profile = repo.restore()
            if (profile == null) reset() else ready(profile)
        } catch (error: IdentityException) {
            if (error.reason in setOf(IdentityError.SessionLost, IdentityError.Storage)) reset(error = error.reason)
            else update { it.copy(phase = IdentityPhase.Locked, error = error.reason) }
        }
    }

    fun resume() = validateSession(force = true)
    fun checkExpiry() = validateSession(force = false)

    private fun validateSession(force: Boolean) {
        if (state.value.phase != IdentityPhase.Ready) return
        run {
            if (force || repo.needsRefresh()) {
                try {
                    val profile = repo.restore()
                    if (profile == null) reset(error = IdentityError.SessionLost)
                    else update { it.copy(profile = profile) }
                } catch (error: IdentityException) {
                    if (error.reason in setOf(IdentityError.SessionLost, IdentityError.Storage)) reset(error = error.reason)
                    else update { it.copy(phase = IdentityPhase.Locked, profile = null, photo = null, contact = null, error = error.reason) }
                }
            }
        }
    }

    private suspend fun ready(profile: RiderProfile, notice: IdentityNotice? = null) {
        update { it.copy(phase = IdentityPhase.Ready, profile = profile, pending = null, draft = LoginDraft(),
            photo = null, contact = null, error = null, notice = notice) }
        if (profile.hasPhoto) {
            try {
                val bytes = repo.photo(profile.id)
                update { it.copy(photo = bytes) }
            } catch (error: IdentityException) {
                if (error.reason == IdentityError.SessionLost) reset(error = error.reason)
            }
        }
    }

    private fun pending(challenge: Challenge): PendingCode {
        val now = SystemClock.elapsedRealtime()
        return PendingCode(challenge.id, now + challenge.seconds * 1000, now + 60_000)
    }

    fun sendCode(draft: LoginDraft) {
        if (state.value.busy || SystemClock.elapsedRealtime() < state.value.retryAt) return
        val phone = normalizePhone(draft.phone)
        if (phone == null || draft.registration && draft.name.trim().isEmpty()) {
            update { it.copy(error = IdentityError.Invalid, draft = draft) }
            return
        }
        val normalized = draft.copy(phone = phone, name = draft.name.trim(), email = draft.email.trim().lowercase())
        update { it.copy(draft = normalized, phase = IdentityPhase.Phone, pending = null) }
        run {
            val registration = if (normalized.registration) Registration(normalized.name, normalized.locale, normalized.email.ifBlank { null }) else null
            val challenge = repo.challenge(phone, registration)
            update { it.copy(phase = IdentityPhase.Otp, pending = pending(challenge)) }
        }
    }

    fun editPhone() {
        if (!state.value.busy) update { it.copy(phase = IdentityPhase.Phone, pending = null, error = null) }
    }

    fun resend() {
        val code = state.value.pending ?: return
        if (state.value.busy || SystemClock.elapsedRealtime() < maxOf(code.resendAt, state.value.retryAt)) return
        sendCode(state.value.draft)
    }

    fun verify(code: String) {
        if (state.value.busy || SystemClock.elapsedRealtime() < state.value.retryAt) return
        val challenge = state.value.pending ?: return
        if (challenge.expired() || !code.matches(Regex("[0-9]{6}"))) {
            update { it.copy(error = IdentityError.Invalid) }; return
        }
        run {
            try { ready(repo.verify(challenge.id, code)) }
            catch (error: IdentityException) {
                // If the server issued and encrypted a session but the first profile read failed,
                // restoring it is safer than replaying the consumed OTP.
                if (error.reason == IdentityError.Network || error.reason == IdentityError.Unavailable) {
                    try {
                        val profile = repo.restore()
                        if (profile != null) { ready(profile); return@run }
                        reset(error = error.reason, phone = state.value.draft.phone)
                        return@run
                    } catch (restoreError: IdentityException) {
                        update { it.copy(phase = IdentityPhase.Locked, pending = null, error = restoreError.reason) }
                        return@run
                    }
                }
                throw error
            }
        }
    }

    fun save(name: String, locale: String, marketing: Boolean, whatsapp: Boolean) = run {
        ready(repo.update(name.trim(), locale, marketing, whatsapp), IdentityNotice.Saved)
    }
    fun saveAccessibility(notes: String) = run { ready(repo.updateAccessibility(notes.trim()), IdentityNotice.Saved) }

    fun signOut() = run {
        val revoked = repo.signOut()
        reset(if (revoked) IdentityNotice.SignedOut else IdentityNotice.LocalSignOut)
    }
    fun startOver() = signOut()

    fun changeContact(channel: String, input: String) {
        val profile = state.value.profile ?: return
        if (state.value.busy || SystemClock.elapsedRealtime() < state.value.retryAt) return
        if (channel !in setOf("email", "phone")) return
        val target = if (channel == "phone") normalizePhone(input) else input.trim().lowercase().takeIf { it.contains("@") && it.length <= 254 }
        if (target == null) { update { it.copy(error = IdentityError.Invalid) }; return }
        run {
            val previous = if (channel == "phone") profile.phone else profile.email
            val needsProof = target != previous
            val challenge = if (needsProof) repo.challenge(profile.phone)
                else repo.contactChallenge(channel, target, null, null)
            update { it.copy(contact = ContactFlow(channel, target,
                if (needsProof) ContactStep.CurrentPhone else ContactStep.NewContact, pending(challenge))) }
        }
    }

    fun confirmContact(code: String) {
        if (state.value.busy || SystemClock.elapsedRealtime() < state.value.retryAt) return
        val flow = state.value.contact ?: return
        if (flow.code.expired() || !code.matches(Regex("[0-9]{6}"))) {
            update { it.copy(error = IdentityError.Invalid) }; return
        }
        run {
            if (flow.step == ContactStep.CurrentPhone) {
                val challenge = repo.contactChallenge(flow.channel, flow.target, flow.code.id, code)
                update { it.copy(contact = flow.copy(step = ContactStep.NewContact, code = pending(challenge))) }
            } else {
                val profile = repo.verifyContact(flow.code.id, code)
                if (profile == null) reset(IdentityNotice.ContactChanged, phone = if (flow.channel == "phone") flow.target else state.value.profile?.phone.orEmpty())
                else ready(profile, IdentityNotice.Saved)
            }
        }
    }

    fun resendContact() {
        val flow = state.value.contact ?: return
        if (SystemClock.elapsedRealtime() >= maxOf(flow.code.resendAt, state.value.retryAt)) {
            // Contact changes always request another current-phone proof before sending a new target code.
            changeContact(flow.channel, flow.target)
        }
    }

    fun cancelContact() {
        if (!state.value.busy) update { it.copy(contact = null, error = null, notice = null) }
    }

    fun uploadPhoto(uri: Uri) {
        val accountId = state.value.profile?.id ?: return
        viewModelScope.launch {
            state.first { !it.busy }
            if (state.value.phase != IdentityPhase.Ready || state.value.profile?.id != accountId) return@launch
            run {
                val resolver = getApplication<Application>().contentResolver
                val mime = resolver.getType(uri) ?: throw IdentityException(IdentityError.Invalid)
                val bytes = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val size = input.read(buffer)
                            if (size == -1) break
                            if (output.size() + size > 5 * 1024 * 1024) throw IdentityException(IdentityError.Invalid)
                            output.write(buffer, 0, size)
                        }
                        output.toByteArray()
                    } ?: throw IdentityException(IdentityError.Invalid)
                }
                ready(repo.uploadPhoto(bytes, mime), IdentityNotice.Saved)
            }
        }
    }
    fun removePhoto() = run { ready(repo.removePhoto(), IdentityNotice.Saved) }
}
