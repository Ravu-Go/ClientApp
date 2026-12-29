package tz.co.ravu.rider.ecosystem

import kotlinx.serialization.json.*
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.booking.integer
import tz.co.ravu.rider.trip.checkedId
import java.time.Instant

internal data class Partner(val id:String,val name:String,val category:String,val address:String?,val phone:String?,val shopId:String?=null)
internal data class Offer(val id:String,val partnerId:String,val title:String,val terms:String,val expires:Instant)
internal data class MemberPass(val code:String,val expires:Instant)
internal data class Provider(val id:String,val name:String,val category:String,val description:String?,val area:String?,val terms:String?)
internal data class ServiceRequest(val id:String,val providerId:String,val status:String,val version:Int,val description:String,val amount:Long?,val terms:String?,val expires:Instant?,val proposed:Instant?)
internal data class ReferralRow(val id:String,val status:String,val reason:String?)
internal data class Referrals(val code:String,val enabled:Boolean,val credit:Long,val rows:List<ReferralRow>)
internal fun JsonObject.date(key:String):Instant?=string(key)?.let { runCatching { Instant.parse(it) }.getOrElse { throw IdentityException(IdentityError.BadResponse) } }
private fun JsonObject.id(key:String="id")=checkedId(required(key))
private fun JsonObject.localized(key:String,locale:String):String = child(key).string(locale) ?: child(key).required("en")
internal fun readPartner(o:JsonObject)=Partner(o.id(),o.required("name"),o.required("category"),o.string("address"),o.string("phone"),o.string("shop_id")?.let(::checkedId))
internal fun readOffer(o:JsonObject,locale:String):Offer {
    if(o.string("status")!="published" || o.string("audience") !in setOf("rider","both")) throw IdentityException(IdentityError.BadResponse)
    return Offer(o.id(),o.id("partner_id"),o.localized("title",locale),o.localized("terms",locale),o.date("ends_at")?:throw IdentityException(IdentityError.BadResponse))
}
internal fun readPass(o:JsonObject,user:String,offer:String):MemberPass {
    if(o.string("user_id")!=user || o.string("partner_offer_id")!=offer || o.string("used_at")!=null) throw IdentityException(IdentityError.BadResponse)
    return MemberPass(o.required("code"),o.date("expires_at")?:throw IdentityException(IdentityError.BadResponse))
}
internal fun readProvider(o:JsonObject)=Provider(o.id(),o.required("name"),o.required("category"),o.string("description"),o.string("area_code"),o.string("policy_terms"))
internal fun readRequest(o:JsonObject,user:String):ServiceRequest {
    if(o.string("user_id")!=user || o.string("currency")!="TZS") throw IdentityException(IdentityError.BadResponse)
    return ServiceRequest(o.id(),o.id("service_provider_id"),o.required("status"),o.integer("version"),o.required("description"),o.string("quoted_amount")?.toLongOrNull(),o.string("quote_terms"),o.date("quote_expires_at"),o.date("proposed_at"))
}
internal fun ServiceRequest.canDecide(now:Instant)=status=="quoted" && amount!=null && amount>0 && !terms.isNullOrBlank() && expires?.isAfter(now)==true && proposed!=null
internal fun readReferrals(o:JsonObject):Referrals = Referrals(o.required("code"),o.flag("rewards_enabled"),o.required("confirmed_credit_tzs").toLongOrNull()?:throw IdentityException(IdentityError.BadResponse),
    (o["referrals"] as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)).map { val row=it.jsonObject; ReferralRow(row.id(),row.required("status"),row.string("reason")) })

internal data class Redemption(val id:String,val status:String,val paid:Long?)
internal fun readRedemption(o:JsonObject,user:String):Redemption {
    if(o.string("user_id")!=user || o.string("currency")!="TZS") throw IdentityException(IdentityError.BadResponse)
    return Redemption(o.id(),o.required("status"),o.string("paid_amount")?.toLongOrNull())
}
