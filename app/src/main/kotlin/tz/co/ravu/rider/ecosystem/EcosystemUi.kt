package tz.co.ravu.rider.ecosystem

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID
import tz.co.ravu.rider.BrandCard
import tz.co.ravu.rider.R
import tz.co.ravu.rider.account.formatDate
import tz.co.ravu.rider.account.tzs
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons as I

private fun key()=UUID.randomUUID().toString()
@Composable private fun Gap()=Spacer(Modifier.height(16.dp))
@Composable private fun Heading(text:String)=Text(text,style=T.Title,color=C.Ink)
@Composable private fun Body(text:String)=Text(text,style=T.Supporting,color=C.Muted)
@Composable private fun CardRow(title:String,subtitle:String?,click:()->Unit){
    Surface(onClick=click,color=C.White,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,C.Line),modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(title,style=T.Emphasis,color=C.Ink);subtitle?.let{Body(it)}}
            Icon(I.Chevron,null,tint=C.Blue)
        }
    }
    Spacer(Modifier.height(12.dp))
}
@Composable private fun Banner(title:String,body:String){
    BrandCard(Modifier.fillMaxWidth().heightIn(min=112.dp)){
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(title,style=T.Tag,color=C.White);Text(body,style=T.Title,color=C.White)
        }
    }
    Gap()
}
@Composable private fun Action(@androidx.annotation.StringRes text:Int,enabled:Boolean=true,action:()->Unit)=IdentityButton(text,enabled,action)
@Composable private fun Secondary(@androidx.annotation.StringRes text:Int,enabled:Boolean=true,action:()->Unit){
    OutlinedButton(onClick=action,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(16.dp)){Text(stringResource(text))}
}
private class Operation {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<IdentityError?>(null)
}
@Composable private fun rememberOperation(sessionLost:()->Unit):Pair<Operation,(suspend ()->Unit)->Unit>{
    val state=remember { Operation() };val scope=rememberCoroutineScope()
    val run:(suspend ()->Unit)->Unit={ action->if(!state.busy){state.busy=true;state.error=null;scope.launch { try{action()}catch(e:IdentityException){if(e.reason in setOf(IdentityError.SessionLost,IdentityError.Unauthorized,IdentityError.Storage))sessionLost() else state.error=e.reason}finally{state.busy=false} }}}
    return state to run
}
@Composable private fun Status(op:Operation){
    IdentityNoticeView(op.error,null)
    if(op.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
}
@Composable internal fun EcosystemFeature(feature:Int,repo:IdentityRepository,profile:RiderProfile,sessionLost:()->Unit,close:()->Unit){
    when(feature){
        R.string.market->MarketFlow(repo,profile,sessionLost,close)
        R.string.services->ServicesFlow(repo,sessionLost,close)
        R.string.m6_referrals->ReferralFlow(repo,sessionLost,close)
    }
}
@Composable private fun MarketFlow(repo:IdentityRepository,profile:RiderProfile,sessionLost:()->Unit,close:()->Unit){
    val (op,run)=rememberOperation(sessionLost)
    var partners by remember{mutableStateOf<List<Partner>?>(null)}
    var offers by remember{mutableStateOf<List<Offer>>(emptyList())}
    var search by rememberSaveable{mutableStateOf("")}
    var selected by remember{mutableStateOf<Partner?>(null)}
    var selectedOffer by remember{mutableStateOf<Offer?>(null)}
    var pass by remember{mutableStateOf<MemberPass?>(null)}
    var passKey by remember{mutableStateOf(key())}
    var now by remember{mutableStateOf(Instant.now())}
    var redemptions by remember{mutableStateOf<List<Redemption>?>(null)}
    fun load(){run{partners=repo.partners("");offers=repo.offers(profile.locale)}}
    LaunchedEffect(Unit){load()}
    LaunchedEffect(pass){while(pass!=null){now=Instant.now();delay(1000)}}
    fun back(){if(op.busy)return;when{redemptions!=null->redemptions=null;pass!=null->{pass=null;passKey=key()};selectedOffer!=null->{selectedOffer=null;passKey=key()};selected!=null->selected=null;else->close()}}
    BackHandler{back()}
    IdentityPage(when{redemptions!=null->R.string.m6_redemptions;pass!=null->R.string.m6_pass;selected!=null->R.string.m6_partner_offer;else->R.string.market},{back()}){
        Status(op);Gap()
        val currentPass=pass;val offer=selectedOffer;val partner=selected
        if(redemptions!=null){
            Heading(stringResource(R.string.m6_redemptions));Gap()
            if(redemptions.orEmpty().isEmpty())Body(stringResource(R.string.m6_no_redemptions))
            redemptions.orEmpty().forEach{item->
                Text("#"+item.id+" · "+item.status.replace('_',' '),style=T.Emphasis)
                item.paid?.let{Body(tzs(it))}
                HorizontalDivider(Modifier.padding(vertical=12.dp),color=C.Line)
            }
        }else if(currentPass!=null && offer!=null && partner!=null){
            Banner(stringResource(R.string.m6_member),profile.name)
            Heading(stringResource(R.string.m6_show_partner));Gap();Body(partner.name+" · "+offer.title);Gap()
            val valid=currentPass.expires.isAfter(now)
            Surface(color=C.Surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    if(valid){Text(currentPass.code,style=T.Title,color=C.Ink);Body(stringResource(R.string.m6_expires,formatDate(currentPass.expires,java.util.Locale.forLanguageTag(profile.locale))))}
                    else Heading(stringResource(R.string.m6_expired))
                }
            }
            Gap();Body(stringResource(R.string.m6_pass_terms));Gap()
            Action(R.string.m6_back_market){pass=null;selectedOffer=null;selected=null;passKey=key()}
        }else if(partner!=null){
            Heading(partner.name);Body(partner.category);partner.address?.let{Body(it)};Gap()
            if(offer==null){
                Heading(stringResource(R.string.m6_offers));Gap()
                val active=offers.filter{it.partnerId==partner.id && it.expires.isAfter(Instant.now())}
                if(active.isEmpty())Body(stringResource(R.string.m6_no_offers))
                active.forEach{CardRow(it.title,it.terms){selectedOffer=it;passKey=key();op.error=null}}
            }else{
                Banner(offer.title,offer.terms)
                Body(stringResource(R.string.m6_pass_terms));Gap()
                if(op.error==IdentityError.Invalid)Body(stringResource(R.string.m6_ineligible))
                Action(R.string.m6_show_pass,!op.busy && offer.expires.isAfter(Instant.now())){run{pass=repo.memberPass(offer.id,passKey)}}
                Gap();Secondary(R.string.m6_back_market){selectedOffer=null;selected=null}
            }
        }else{
            OutlinedTextField(search,{if(it.length<=100)search=it},placeholder={Text(stringResource(R.string.m6_search))},singleLine=true,modifier=Modifier.fillMaxWidth())
            Gap();Banner(stringResource(R.string.m6_membership),stringResource(R.string.m6_explore_offers))
            Secondary(R.string.m6_redemptions,!op.busy){run{redemptions=repo.redemptions()}}

            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(selected=true,onClick={search=""},label={Text(stringResource(R.string.m6_all_partners))})
                FilterChip(selected=false,onClick={search="";load()},label={Text(stringResource(R.string.retry))})
            }
            Gap()
            val data=partners
            if(data==null && !op.busy){Body(stringResource(R.string.m6_offline));Gap();Action(R.string.retry){load()}}
            else if(data!=null){
                val filtered=data.filter{p->search.isBlank()||p.name.contains(search,true)||p.category.contains(search,true)||offers.any{it.partnerId==p.id&&it.title.contains(search,true)}}
                if(filtered.isEmpty())Body(stringResource(R.string.m6_no_partners))
                filtered.groupBy{it.category}.forEach{(category,rows)->
                    Heading(category.replaceFirstChar{it.uppercase()});Gap()
                    rows.forEach{p->CardRow(p.name,p.address){selected=p;op.error=null}}
                }
            }
        }
    }
}
private val categoryLabels=mapOf("building_consultation" to R.string.m6_building,"towing_recovery" to R.string.m6_towing,"salon" to R.string.m6_salon,"electrical" to R.string.m6_electric,"plumbing" to R.string.m6_plumbing,"babysitting" to R.string.m6_care)
private val categoryArt=mapOf("building_consultation" to R.drawable.m6_building,"towing_recovery" to R.drawable.m6_towing,"salon" to R.drawable.m6_salon,"electrical" to R.drawable.m6_electric,"plumbing" to R.drawable.m6_plumbing,"babysitting" to R.drawable.m6_care)
@Composable internal fun CategoryTile(code:String,modifier:Modifier=Modifier,click:()->Unit){
    Surface(onClick=click,color=C.Surface,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,C.Line),modifier=modifier.heightIn(min=125.dp)){
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Text(stringResource(categoryLabels.getValue(code)),style=T.Emphasis,color=C.Ink,modifier=Modifier.weight(1f))
            Image(painterResource(categoryArt.getValue(code)),null,Modifier.size(80.dp))
            Icon(I.Chevron,null,tint=C.Blue)
        }
    }
}
@Composable internal fun CompactCategory(code:String,modifier:Modifier=Modifier,click:()->Unit){
    Surface(onClick=click,color=C.Surface,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,C.Line),modifier=modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween){
            Image(painterResource(categoryArt.getValue(code)),null,Modifier.weight(1f).sizeIn(maxWidth=100.dp,maxHeight=100.dp))
            Row(verticalAlignment=Alignment.CenterVertically){Text(stringResource(categoryLabels.getValue(code)),style=T.Emphasis,modifier=Modifier.weight(1f));Icon(I.Chevron,null,tint=C.Blue)}
        }
    }
}
@Composable private fun ServicesFlow(repo:IdentityRepository,sessionLost:()->Unit,close:()->Unit){
    val (op,run)=rememberOperation(sessionLost)
    var categories by remember{mutableStateOf<List<String>?>(null)}
    var category by remember{mutableStateOf<String?>(null)}
    var providers by remember{mutableStateOf<List<Provider>?>(null)}
    var provider by remember{mutableStateOf<Provider?>(null)}
    var form by rememberSaveable{mutableStateOf(false)}
    var requests by remember{mutableStateOf<List<ServiceRequest>?>(null)}
    var request by remember{mutableStateOf<ServiceRequest?>(null)}
    var description by rememberSaveable{mutableStateOf("")}
    var location by rememberSaveable{mutableStateOf("")}
    var consent by rememberSaveable{mutableStateOf(false)}
    var requestKey by rememberSaveable{mutableStateOf(key())}
    var accepted by remember{mutableStateOf(false)}
    fun load(){run{categories=repo.serviceCategories()}}
    fun back(){if(op.busy)return;op.error=null;when{request!=null->{request=null;accepted=false};requests!=null->requests=null;form->form=false;provider!=null->provider=null;category!=null->{category=null;providers=null};else->close()}}
    LaunchedEffect(Unit){load()}
    BackHandler{back()}
    IdentityPage(when{request!=null->R.string.m6_request_status;requests!=null->R.string.m6_requests;form->R.string.m6_quote;provider!=null->R.string.m6_provider;category!=null->R.string.m6_providers;else->R.string.services},{back()}){
        Status(op);Gap()
        val selected=request;val p=provider;val cat=category
        when{
            selected!=null->{
                Heading(stringResource(R.string.m6_request_status));Gap()
                Body(selected.description);Gap()
                Banner(stringResource(R.string.m6_status),selected.status.replace('_',' ').replaceFirstChar{it.uppercase()})
                if(selected.status=="awaiting_quote")Body(stringResource(R.string.m6_waiting))
                selected.amount?.let{Heading(tzs(it));Gap()}
                selected.terms?.let{Body(it);Gap()}
                selected.proposed?.let{Body(formatDate(it,java.util.Locale.getDefault()));Gap()}
                selected.expires?.let{Body(stringResource(R.string.m6_expires,formatDate(it,java.util.Locale.getDefault())));Gap()}
                if(selected.canDecide(Instant.now())){
                    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(accepted,{accepted=it});Text(stringResource(R.string.m6_accept_terms))}
                    Action(R.string.m6_accept_quote,accepted&&!op.busy){run{request=repo.decideService(selected,"accept","quote-${selected.id}-${selected.version}-accept");accepted=false}}
                    Gap();Secondary(R.string.m6_decline_quote,!op.busy){run{request=repo.decideService(selected,"decline","quote-${selected.id}-${selected.version}-decline");accepted=false}}
                }
                Gap();Secondary(R.string.retry,!op.busy){run{request=repo.serviceRequest(selected.id)}}
            }
            requests!=null->{
                if(requests.orEmpty().isEmpty())Body(stringResource(R.string.m6_no_requests))
                requests.orEmpty().forEach{item->CardRow(item.description,item.status.replace('_',' ')){run{request=repo.serviceRequest(item.id);accepted=false}}}
                Secondary(R.string.retry,!op.busy){run{requests=repo.serviceRequests()}}
            }
            form && p!=null->{
                Heading(p.name);Body(stringResource(R.string.m6_no_payment));Gap()
                OutlinedTextField(description,{if(it.length<=4000)description=it},label={Text(stringResource(R.string.m6_work))},minLines=3,modifier=Modifier.fillMaxWidth(),enabled=!op.busy)
                Gap();OutlinedTextField(location,{if(it.length<=255)location=it},label={Text(stringResource(R.string.m6_location))},modifier=Modifier.fillMaxWidth(),enabled=!op.busy)
                Gap();Body(stringResource(R.string.m6_quote_notice))
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(consent,{consent=it},enabled=!op.busy);Text(stringResource(R.string.m6_consent))}
                Gap();Action(R.string.m6_send_quote,!op.busy&&consent&&description.trim().length>=5&&location.isNotBlank()){
                    run{request=repo.requestService(p.id,description.trim(),location.trim(),requestKey);form=false;description="";location="";consent=false;requestKey=key()}
                }
                Gap();Secondary(R.string.m6_back_provider){form=false}
            }
            p!=null->{
                Banner(p.name,p.description.orEmpty());Heading(stringResource(R.string.m6_about));Gap()
                p.description?.let{Body(it)};p.area?.let{Body(it)};p.terms?.let{Body(it)};Gap()
                Body(stringResource(R.string.m6_quote_notice));Gap()
                Action(R.string.m6_quote){form=true;op.error=null}
            }
            cat!=null->{
                Heading(stringResource(categoryLabels.getValue(cat)));Gap()
                if(providers.orEmpty().isEmpty()&&!op.busy)Body(stringResource(R.string.m6_no_providers))
                providers.orEmpty().forEach{item->CardRow(item.name,item.description){provider=item;description="";location="";consent=false;requestKey=key()}}
                if(op.error!=null)Secondary(R.string.retry){run{providers=repo.providers(cat)}}
            }
            else->{
                Banner(stringResource(R.string.m6_everyday),stringResource(R.string.m6_find_service))
                Secondary(R.string.m6_requests,!op.busy){run{requests=repo.serviceRequests()}}
                Gap();Heading(stringResource(R.string.m6_all_services));Gap()
                val available=categoryLabels.keys.filter{it in categories.orEmpty()}
                val select:(String)->Unit={c->category=c;providers=null;run{providers=repo.providers(c)}}
                available.filter{it in setOf("building_consultation","towing_recovery")}.forEach{c->CategoryTile(c,Modifier.fillMaxWidth()){select(c)};Gap()}
                val middle=available.filter{it in setOf("salon","electrical","plumbing")}
                if(middle.size==3){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(16.dp)){
                            listOf("salon","electrical").forEach{c->CompactCategory(c,Modifier.height(115.dp)){select(c)}}
                        }
                        CompactCategory("plumbing",Modifier.weight(1f).height(246.dp)){select("plumbing")}
                    }
                    Gap()
                }else middle.forEach{c->CategoryTile(c,Modifier.fillMaxWidth()){select(c)};Gap()}
                if("babysitting" in available){CategoryTile("babysitting",Modifier.fillMaxWidth()){select("babysitting")};Gap()}
                if(categories==null&&!op.busy)Action(R.string.retry){load()}
            }
        }
    }
}
@Composable private fun ReferralFlow(repo:IdentityRepository,sessionLost:()->Unit,close:()->Unit){
    val (op,run)=rememberOperation(sessionLost)
    var data by remember{mutableStateOf<Referrals?>(null)}
    var referralCode by rememberSaveable{mutableStateOf("")}
    var codeKey by rememberSaveable{mutableStateOf(key())}
    var attributed by rememberSaveable{mutableStateOf(false)}
    var copied by remember{mutableStateOf(false)}
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    fun load(){run{data=repo.referrals()}}
    LaunchedEffect(Unit){load()}
    BackHandler{close()}
    IdentityPage(R.string.m6_referrals,close){
        Status(op);Gap()
        val info=data
        Banner(stringResource(R.string.m6_referrals),stringResource(R.string.m6_invite))
        if(info!=null){
            Heading(stringResource(R.string.m6_invite_code));Gap()
            Surface(color=C.Surface,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                Row(Modifier.padding(20.dp),verticalAlignment=Alignment.CenterVertically){Text(info.code,style=T.Title,modifier=Modifier.weight(1f));TextButton(onClick={clipboard.setText(AnnotatedString(info.code));copied=true}){Text(stringResource(R.string.m6_copy))}}
            }
            if(copied)Body(stringResource(R.string.m6_copied))
            Gap();Action(R.string.m6_share){val intent=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,context.getString(R.string.m6_share_text,info.code))};context.startActivity(Intent.createChooser(intent,null))}
            Gap();Heading(stringResource(R.string.m6_how));Gap()
            Body(stringResource(R.string.m6_steps));Gap()
            Banner(stringResource(R.string.m6_confirmed),tzs(info.credit))
            if(!info.enabled)Body(stringResource(R.string.m6_reward_pending));Gap()
            Heading(stringResource(R.string.m6_activity));Gap()
            if(info.rows.isEmpty())Body(stringResource(R.string.m6_no_referrals))
            info.rows.forEach{row->Text("#"+row.id+" · "+row.status.replace('_',' '),style=T.Emphasis);row.reason?.let{Body(it)};HorizontalDivider(Modifier.padding(vertical=12.dp),color=C.Line)}
            Gap()
            if(!attributed){
                OutlinedTextField(referralCode,{if(it.length<=20){referralCode=it;codeKey=key()}},label={Text(stringResource(R.string.m6_enter_code))},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!op.busy)
                Gap();Action(R.string.m6_apply_code,!op.busy&&referralCode.isNotBlank()){run{repo.attributeReferral(referralCode.trim(),codeKey);attributed=true}}
            }else Body(stringResource(R.string.m6_attributed))
        }else if(!op.busy)Action(R.string.retry){load()}
    }
}
