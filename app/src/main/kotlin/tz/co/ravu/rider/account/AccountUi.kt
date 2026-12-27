package tz.co.ravu.rider.account

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import tz.co.ravu.rider.MotionSurface
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import tz.co.ravu.rider.R
import tz.co.ravu.rider.trip.*
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons as I

@Composable private fun LocalError(error: IdentityError?) { IdentityNoticeView(error, null) }
private fun sessionError(error: IdentityError) = error in setOf(IdentityError.SessionLost, IdentityError.Unauthorized, IdentityError.Storage)
private fun dateToday(time: Instant?): Boolean = time?.atZone(ZoneId.of("Africa/Dar_es_Salaam"))?.toLocalDate() == Instant.now().atZone(ZoneId.of("Africa/Dar_es_Salaam")).toLocalDate()
private fun statusText(status: String) = when(status) {
    "scheduled" -> R.string.booking_scheduled; "searching" -> R.string.booking_searching; "accepted" -> R.string.trip_confirmed; "arrived" -> R.string.trip_arrived
    "in_progress" -> R.string.trip_underway; "awaiting_fare" -> R.string.trip_fare_due; "completed" -> R.string.trip_completed; "cancelled" -> R.string.trip_cancelled; else -> R.string.trip_expired
}
@Composable private fun productName(code: String?) = when(code) { "share" -> "Ravu Share"; "go" -> "Ravu Go"; "xl" -> "Ravu XL"; else -> stringResource(R.string.trips) }

@Composable internal fun TripHistory(repo: IdentityRepository, sessionLost: () -> Unit, openTrip: (String) -> Unit) {
    var trips by remember { mutableStateOf<List<TripSummary>?>(null) }
    var error by remember { mutableStateOf<IdentityError?>(null) }
    var upcoming by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(repo, owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            try { trips = repo.history(); error = null } catch(e: IdentityException) { if(sessionError(e.reason)) sessionLost() else error = e.reason }
            delay(15000)
        }
    } }
    HistoryContent(trips, upcoming, { upcoming = it }, error, openTrip)
}

@Composable internal fun HistoryContent(trips: List<TripSummary>?, upcoming: Boolean, select: (Boolean)->Unit, error: IdentityError?, openTrip: (String)->Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Text(stringResource(R.string.trips), style = T.ScreenTitle, color = C.Ink)
    Text(stringResource(R.string.m5_my_trips_sub), style = T.Supporting, color = C.Muted)
    Row(Modifier.fillMaxWidth().background(C.Surface, RoundedCornerShape(16.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(false to R.string.m5_past, true to R.string.m5_upcoming).forEach { (next,label) ->
            Surface(onClick = { select(next) }, color = if (upcoming == next) C.White else C.Surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) { Text(stringResource(label), Modifier.padding(12.dp), textAlign = TextAlign.Center, color = if (upcoming == next) C.Blue else C.Muted, style = T.Emphasis) }
        }
    }
    LocalError(error)
    if (trips == null && error == null) CircularProgressIndicator()
    val visible = trips.orEmpty().filter { (it.status in activeTripStatuses) == upcoming }
    if (trips != null && visible.isEmpty()) Text(stringResource(R.string.m5_no_trips), style = T.Supporting, color = C.Muted)
    visible.groupBy { dateToday(it.time) }.forEach { (today, rows) ->
        Text(stringResource(if (today) R.string.m5_today else R.string.m5_earlier), style = T.Tag, color = C.Muted, modifier = Modifier.padding(top = 12.dp))
        rows.forEach { ride -> MotionSurface(onClick = { openTrip(ride.id) }, color = C.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.Line)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.ravu_vehicle), null, modifier = Modifier.size(80.dp, 44.dp), contentScale = ContentScale.Fit)
                    Column(Modifier.weight(1f)) { Text(productName(ride.product), style = T.Emphasis, color = C.Ink); ride.time?.let { Text(formatDate(it,locale), style = T.Supporting, color = C.Muted) } }
                    Text(stringResource(statusText(ride.status)), style = T.Tag, color = C.Blue)
                }
                RouteRows(ride.pickup, ride.destination)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ride.amount?.let(::tzs).orEmpty(), style = T.Emphasis, color = C.Ink)
                    Text(stringResource(if (ride.status in setOf("completed","awaiting_fare")) R.string.m5_view_receipt else R.string.trip_track), style = T.Tag, color = C.Blue)
                }
            }
        } }
    }
}

@Composable private fun RouteRows(pickup: String, destination: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top=8.dp)) {
            Box(Modifier.size(12.dp).background(C.Blue,CircleShape)); Box(Modifier.width(2.dp).height(45.dp).background(C.Line)); Box(Modifier.size(10.dp).background(C.Navy,RoundedCornerShape(2.dp)))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.m5_pickup).uppercase(),style=T.Tag,color=C.Muted); Text(pickup,style=T.Emphasis,color=C.Ink)
            Spacer(Modifier.height(8.dp)); Text(stringResource(R.string.m5_dropoff).uppercase(),style=T.Tag,color=C.Muted); Text(destination,style=T.Emphasis,color=C.Ink)
        }
    }
}

@Composable private fun FareCard(receipt: RideReceipt, product: String?, receiptScreen: Boolean = false) {
    val locale=LocalConfiguration.current.locales[0]
    Surface(color=C.Navy,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()) {
        Box {
            Image(painterResource(R.drawable.ravu_card_pattern),null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
            Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text(if(receiptScreen) productName(product).uppercase() else stringResource(if(receipt.paid) R.string.m5_total_paid else R.string.m5_total_due).uppercase(),style=T.Tag,color=C.White)
                    Surface(color=C.PatternDeep,shape=RoundedCornerShape(16.dp)) { Text(stringResource(if(receipt.paid) R.string.m5_paid else R.string.m5_due),Modifier.padding(horizontal=14.dp,vertical=5.dp),style=T.Tag,color=C.White) }
                }
                Text(tzs(receipt.amount),style=T.Title.copy(fontSize=32.sp,lineHeight=38.sp),color=C.White)
                Text(stringResource(if(receipt.paid) R.string.m5_cash_paid else R.string.m5_cash_due),style=T.Supporting,color=C.White)
                if(receiptScreen) Text(formatDate(receipt.collectedAt?:receipt.endedAt,locale),style=T.Tag,color=C.White)
            }
        }
    }
}

@Composable internal fun CompletionFlow(trip: ActiveTrip, repo: IdentityRepository, sessionLost: ()->Unit, close: ()->Unit, onIncident: (()->Unit)? = null, initialReceipt: Boolean = false) {
    var receipt by remember(trip.id) { mutableStateOf<RideReceipt?>(null) }
    var error by remember(trip.id) { mutableStateOf<IdentityError?>(null) }
    var receiptPage by remember(trip.id) { mutableStateOf(initialReceipt) }
    var support by remember(trip.id) { mutableStateOf(false) }
    var rating by remember(trip.id) { mutableIntStateOf(0) }
    var note by remember(trip.id) { mutableStateOf("") }
    var tags by remember(trip.id) { mutableStateOf(setOf<String>()) }
    var submitted by remember(trip.id) { mutableStateOf(false) }
    var busy by remember(trip.id) { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    fun load() { if(busy)return;busy=true;scope.launch { try { receipt=repo.receipt(trip.id);error=null } catch(e:IdentityException){ if(sessionError(e.reason))sessionLost() else error=e.reason } finally {busy=false} } }
    LaunchedEffect(trip.id,trip.status) { load() }
    BackHandler { if(support) support=false else if(receiptPage && !initialReceipt)receiptPage=false else close() }
    if(support){ SupportFlow(repo, sessionLost, null, trip.id) { support=false };return }
    if(receiptPage && receipt!=null){ ReceiptScreen(trip,requireNotNull(receipt),{if(initialReceipt)close() else receiptPage=false},{support=true});return }
    val actual=receipt
    IdentityPage(R.string.trip_completed,close){
        LocalError(error)
        if(actual==null){ if(busy)CircularProgressIndicator();IdentityButton(R.string.retry,!busy){load()};return@IdentityPage }
        CompletionContent(trip,actual,rating,{rating=it},note,{if(it.length<=1500)note=it},tags,{tags=it},submitted || trip.riderRating!=null,busy,
            onReceipt={receiptPage=true},onSubmit={
                if(busy)return@CompletionContent
                if(trip.status!="completed" || submitted || trip.riderRating!=null || rating==0){close();return@CompletionContent}
                busy=true;error=null;scope.launch { try { repo.rateRide(trip.id,rating,(tags.toList()+note).filter{it.isNotBlank()}.joinToString(" · "));submitted=true;close() }
                    catch(e:IdentityException){ if(sessionError(e.reason))sessionLost() else { error=e.reason; if(e.reason==IdentityError.Invalid){ val latest=runCatching { repo.trip(trip.id) }.getOrNull(); if(latest?.riderRating!=null)submitted=true } } } finally{busy=false} }
            }, onIncident=onIncident)
    }
}

@Composable internal fun CompletionContent(trip: ActiveTrip,receipt:RideReceipt,rating:Int,setRating:(Int)->Unit,note:String,setNote:(String)->Unit,tags:Set<String>,setTags:(Set<String>)->Unit,rated:Boolean,busy:Boolean,onReceipt:()->Unit,onSubmit:()->Unit,onIncident:(()->Unit)?=null){
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.padding(top=10.dp).size(80.dp).background(C.Pale,CircleShape),contentAlignment=Alignment.Center){Icon(I.Check,null,tint=C.Blue,modifier=Modifier.size(36.dp))}
        Spacer(Modifier.height(14.dp));Text(stringResource(R.string.m5_arrived),style=T.Title,color=C.Ink);Text(stringResource(R.string.m5_thanks),style=T.Supporting,color=C.Muted,modifier=Modifier.padding(vertical=8.dp))
    }
    Spacer(Modifier.height(18.dp));FareCard(receipt,trip.product)
    if(trip.status=="completed" && !rated){
        Text(stringResource(R.string.m5_rate_title),style=T.Emphasis,modifier=Modifier.fillMaxWidth().padding(top=22.dp),textAlign=TextAlign.Center)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){(1..5).forEach{star->IconButton(onClick={setRating(star)},enabled=!busy){Text(if(star<=rating)"★" else "☆",color=C.Gold,fontSize=30.sp,modifier=Modifier.padding(2.dp))}}}
        Text(stringResource(R.string.m5_what_went_well),style=T.Supporting,color=C.Muted)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(R.string.m5_safe_driving,R.string.m5_clean_car,R.string.m5_friendly).forEach{res->val label=stringResource(res);FilterChip(selected=label in tags,onClick={setTags(if(label in tags)tags-label else tags+label)},label={Text(label,style=T.Tag)},modifier=Modifier.weight(1f),enabled=!busy)}}
        OutlinedTextField(note,setNote,placeholder={Text(stringResource(R.string.m5_optional_note))},modifier=Modifier.fillMaxWidth().height(95.dp),enabled=!busy)
    }else if(rated)Text(stringResource(R.string.m5_rated),color=C.Success,style=T.Supporting,modifier=Modifier.padding(vertical=16.dp))
    TextButton(onClick=onReceipt){Icon(I.Document,null,tint=C.Blue);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.m5_view_receipt),color=C.Blue)}
    onIncident?.let{TextButton(onClick=it){Text(stringResource(R.string.trip_incident))}}
    IdentityButton(if(trip.status=="completed"&&!rated&&rating>0)R.string.m5_submit_home else R.string.home,!busy,onSubmit)
}

@Composable internal fun ReceiptScreen(trip:ActiveTrip,receipt:RideReceipt,back:()->Unit,help:()->Unit){
    val context=LocalContext.current; val scope=rememberCoroutineScope(); var saved by remember{mutableStateOf<Boolean?>(null)}
    val locale=LocalConfiguration.current.locales[0]
    val lines=listOf(context.getString(R.string.m5_receipt),"Ravu · #${receipt.rideId}",tzs(receipt.amount),context.getString(if(receipt.paid)R.string.m5_cash_paid else R.string.m5_cash_due),formatDate(receipt.collectedAt?:receipt.endedAt,locale),trip.pickup.address,trip.destination.address,receipt.driverName.orEmpty(),context.getString(R.string.m5_distance,receipt.distance/1000.0),context.getString(if(receipt.durationSeconds!=null)R.string.m5_duration else R.string.m5_est_duration,(receipt.durationSeconds?:receipt.estimateSeconds)/60))
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->if(uri!=null)scope.launch{saved=withContext(Dispatchers.IO){runCatching{
        val pdf=PdfDocument();try{val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,1).create()); val paint=Paint().apply{textSize=16f;isAntiAlias=true};var y=60f;lines.forEach{line->line.chunked(55).forEach{piece->page.canvas.drawText(piece,40f,y,paint);y+=24f}};pdf.finishPage(page);requireNotNull(context.contentResolver.openOutputStream(uri)).use{pdf.writeTo(it)}}finally{pdf.close()};true}.getOrDefault(false)}}}
    IdentityPage(R.string.m5_receipt,back){
        ReceiptContent(trip,receipt,help,{launcher.launch("Ravu-receipt-${receipt.rideId}.pdf")})
        saved?.let{Text(stringResource(if(it)R.string.m5_receipt_saved else R.string.m5_receipt_failed),color=if(it)C.Success else C.Error,style=T.Supporting)}
    }
}
@Composable internal fun ReceiptContent(trip:ActiveTrip,receipt:RideReceipt,help:()->Unit,download:()->Unit){
    FareCard(receipt,trip.product,true)
    Text(stringResource(R.string.m5_receipt_ref,receipt.rideId),style=T.Emphasis,modifier=Modifier.padding(top=20.dp,bottom=16.dp))
    RouteRows(trip.pickup.address,trip.destination.address);HorizontalDivider(Modifier.padding(vertical=16.dp),color=C.Line)
    receipt.driverName?.let{Text(it,style=T.Emphasis,color=C.Ink)}
    Text(stringResource(R.string.m5_distance,receipt.distance/1000.0)+" · "+stringResource(if(receipt.durationSeconds!=null)R.string.m5_duration else R.string.m5_est_duration,(receipt.durationSeconds?:receipt.estimateSeconds)/60),style=T.Supporting,color=C.Muted,modifier=Modifier.padding(top=6.dp))
    HorizontalDivider(Modifier.padding(vertical=16.dp),color=C.Line)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(stringResource(R.string.m5_ride_fare),style=T.Supporting,color=C.Muted);Text(tzs(receipt.amount),style=T.Supporting)}
    HorizontalDivider(Modifier.padding(vertical=18.dp),color=C.Line)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(stringResource(if(receipt.paid)R.string.m5_total_paid else R.string.m5_total_due),style=T.Title);Text(tzs(receipt.amount),style=T.Title)}
    TextButton(onClick=help){Text(stringResource(R.string.m5_need_help),color=C.Blue)}
    Spacer(Modifier.height(12.dp));IdentityButton(R.string.m5_download_receipt, onClick=download)
}

@Composable internal fun AccountFeature(feature:Int,repo:IdentityRepository,profile:RiderProfile,sessionLost:()->Unit,openTrip:(String)->Unit,close:()->Unit){
    if(feature in setOf(R.string.market,R.string.services,R.string.m6_referrals)) {
        tz.co.ravu.rider.ecosystem.EcosystemFeature(feature,repo,profile,sessionLost,close)
        return
    }
    when(feature){
        R.string.notifications->NotificationsFlow(repo,profile.locale,sessionLost,openTrip,close)
        R.string.profile_support->SupportFlow(repo,sessionLost,profile.email,null,close)
        R.string.m5_close_account->ClosureFlow(repo,sessionLost,close)
    }
}

@Composable internal fun NotificationsFlow(repo:IdentityRepository,locale:String,sessionLost:()->Unit,openTrip:(String)->Unit,close:()->Unit){
    var notices by remember{mutableStateOf<List<AccountNotice>?>(null)};var prefs by remember{mutableStateOf<Map<String,Boolean>?>(null)};var settings by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf<IdentityError?>(null)};val scope=rememberCoroutineScope()
    fun run(action:suspend ()->Unit){if(busy)return;busy=true;error=null;scope.launch{try{action()}catch(e:IdentityException){if(sessionError(e.reason))sessionLost()else error=e.reason}finally{busy=false}}}
    LaunchedEffect(repo){run{notices=repo.notifications(locale)}}
    BackHandler{if(settings)settings=false else close()}
    IdentityPage(if(settings)R.string.m5_notice_preferences else R.string.notifications,{if(settings)settings=false else close()}){
        LocalError(error);if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(settings){
            val names=listOf(R.string.m5_notice_trips,R.string.m5_notice_receipts,R.string.m5_notice_reminders,R.string.m5_notice_offers)
            preferenceKeys.forEachIndexed{i,key->Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){Text(stringResource(names[i]),Modifier.weight(1f),style=T.Emphasis);Switch(checked=prefs?.get(key)==true,onCheckedChange={value->run{prefs=repo.savePreference(key,value)}},enabled=prefs!=null&&!busy)}}
            Text(stringResource(R.string.m5_safety_notices),style=T.Supporting,color=C.Muted)
        }else{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){TextButton(enabled=!busy&&notices.orEmpty().any{!it.read},onClick={run{repo.readAllNotifications();notices=repo.notifications(locale)}}){Text(stringResource(R.string.m5_read_all),color=C.Blue)}}
            NoticeContent(notices.orEmpty(),{notice->run{if(!notice.read){val changed=repo.readNotification(notice.id,locale);notices=notices.orEmpty().map{if(it.id==changed.id)changed else it}};notice.rideId?.let(openTrip)}}, {settings=true;run{prefs=repo.preferences()}})
            if(notices==null&&!busy)IdentityButton(R.string.retry){run{notices=repo.notifications(locale)}}
        }
    }
}
@Composable internal fun NoticeContent(notices:List<AccountNotice>,open:(AccountNotice)->Unit,settings:()->Unit){
    val locale=LocalConfiguration.current.locales[0]
    if(notices.isEmpty())Text(stringResource(R.string.m5_no_notices),style=T.Supporting,color=C.Muted)
    notices.groupBy{dateToday(it.createdAt)}.forEach{(today,rows)->
        Text(stringResource(if(today)R.string.m5_today else R.string.m5_earlier),style=T.Tag,color=C.Muted,modifier=Modifier.padding(top=16.dp,bottom=12.dp))
        rows.forEach{n->MotionSurface(onClick={open(n)},color=if(n.read)C.White else C.Pale,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth().padding(bottom=10.dp)){
            Row(Modifier.padding(14.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Box(Modifier.size(40.dp).background(C.White,CircleShape),contentAlignment=Alignment.Center){Icon(if(n.type=="receipts")I.Document else if(n.type=="offers")I.Gift else I.Shield,null,tint=C.Blue)}
                Column(Modifier.weight(1f)){Text(n.title,style=T.Emphasis,color=C.Ink);Text(n.body,style=T.Supporting,color=C.Muted,modifier=Modifier.padding(vertical=4.dp));Text(formatDate(n.createdAt,locale),style=T.Tag,color=C.Muted)}
                if(!n.read)Box(Modifier.padding(top=8.dp).size(7.dp).background(C.Blue,CircleShape))
            }
        }}
    }
    Spacer(Modifier.height(36.dp));Surface(onClick=settings,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,C.Line),color=C.White){Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){Icon(I.Bell,null,tint=C.Blue);Text(stringResource(R.string.m5_notice_preferences),Modifier.weight(1f),style=T.Emphasis);Icon(I.Chevron,null)}}
}

@Composable internal fun SupportFlow(repo:IdentityRepository,sessionLost:()->Unit,email:String?,rideId:String?,close:()->Unit){
    var cases by remember{mutableStateOf<List<SupportCase>?>(null)};var detail by remember{mutableStateOf<CaseDetail?>(null)};var creating by remember{mutableStateOf(rideId!=null)};var confirmed by remember{mutableStateOf<SupportCase?>(null)};var message by remember{mutableStateOf("")};var category by remember{mutableStateOf("ride_dispute")};var key by remember{mutableStateOf(UUID.randomUUID().toString())};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf<IdentityError?>(null)};val scope=rememberCoroutineScope()
    fun run(action:suspend()->Unit){if(busy)return;busy=true;error=null;scope.launch{try{action()}catch(e:IdentityException){if(sessionError(e.reason))sessionLost()else error=e.reason}finally{busy=false}}}
    LaunchedEffect(repo){if(!creating)run{cases=repo.supportCases()}}
    fun back(){if(confirmed!=null||creating||detail!=null){confirmed=null;creating=false;detail=null;message="";run{cases=repo.supportCases()}}else close()}
    BackHandler(onBack=::back)
    val title=when{confirmed!=null->R.string.m5_message_received;creating->R.string.m5_send_message;detail!=null->R.string.profile_support;else->R.string.profile_support}
    IdentityPage(title,::back){
        LocalError(error);if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        val sent=confirmed;val selected=detail
        when{sent!=null->{Column(Modifier.fillMaxWidth().padding(vertical=48.dp),horizontalAlignment=Alignment.CenterHorizontally){Box(Modifier.size(90.dp).background(C.Pale,CircleShape),contentAlignment=Alignment.Center){Icon(I.Check,null,tint=C.Blue,modifier=Modifier.size(42.dp))};Spacer(Modifier.height(24.dp));Text(stringResource(R.string.m5_message_received),style=T.Title);Text(stringResource(R.string.m5_case_ref,sent.id),style=T.Supporting,color=C.Muted)};IdentityButton(R.string.m5_view_case){run{detail=repo.supportCase(sent.id);confirmed=null;creating=false}}}
            creating->{SupportForm(email,category,{category=it;key=UUID.randomUUID().toString()},message,{if(it.length<=1000){message=it;key=UUID.randomUUID().toString()}},busy,{run{confirmed=repo.submitSupport(category,"Trip or account question",message.trim(),rideId,key);message=""}})}
            selected!=null->{Text(selected.ticket.subject,style=T.Title);Text(selected.ticket.status,style=T.Supporting,color=C.Muted);selected.messages.forEach{msg->Row(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalArrangement=if(msg.mine)Arrangement.End else Arrangement.Start){Surface(color=if(msg.mine)C.Pale else C.Surface,shape=RoundedCornerShape(12.dp)){Text(msg.body,Modifier.padding(12.dp),style=T.Supporting)}}};if(selected.ticket.status!="closed"){OutlinedTextField(message,{if(it.length<=1000){message=it;key=UUID.randomUUID().toString()}},modifier=Modifier.fillMaxWidth(),placeholder={Text(stringResource(R.string.trip_message_hint))});IdentityButton(R.string.trip_send_message,!busy&&message.isNotBlank()){run{repo.replySupport(selected.ticket.id,message.trim(),key);message="";key=UUID.randomUUID().toString();detail=repo.supportCase(selected.ticket.id)}}}}
            else->{Text(stringResource(R.string.m5_how_help),style=T.Title);Text(stringResource(R.string.m5_support_cases),style=T.Supporting,color=C.Muted,modifier=Modifier.padding(bottom=16.dp));IdentityButton(R.string.m5_send_message,!busy){creating=true;message="";key=UUID.randomUUID().toString()};cases.orEmpty().forEach{ticket->Surface(onClick={run{detail=repo.supportCase(ticket.id)}},shape=RoundedCornerShape(12.dp),color=C.Surface,modifier=Modifier.fillMaxWidth().padding(top=12.dp)){Column(Modifier.padding(16.dp)){Text(ticket.subject,style=T.Emphasis);Text(ticket.status+" · #"+ticket.id,style=T.Supporting,color=C.Muted)}}};if(cases==null&&!busy)IdentityButton(R.string.retry){run{cases=repo.supportCases()}}}
        }
    }
}

@Composable internal fun SupportForm(email:String?,category:String,setCategory:(String)->Unit,message:String,setMessage:(String)->Unit,busy:Boolean,send:()->Unit){
    var menu by remember{mutableStateOf(false)};val options=mapOf("ride_dispute" to R.string.m5_topic_trip,"payment" to R.string.m5_topic_payment,"other" to R.string.m5_topic_other)
    Text(stringResource(R.string.m5_how_help),style=T.Title);Text(stringResource(R.string.m5_how_help_sub),style=T.Supporting,color=C.Muted,modifier=Modifier.padding(top=8.dp,bottom=24.dp))
    Text(stringResource(R.string.m5_topic),style=T.Emphasis);Surface(onClick={menu=true},color=C.White,border=BorderStroke(1.dp,C.Line),shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth().padding(vertical=8.dp)){Row(Modifier.padding(18.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(stringResource(options.getValue(category)),style=T.Supporting);Icon(I.Chevron,null)}}
    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){options.forEach{(value,res)->DropdownMenuItem(text={Text(stringResource(res))},onClick={setCategory(value);menu=false})}}
    Text(stringResource(R.string.m5_reply_email),style=T.Emphasis);OutlinedTextField(email?:stringResource(R.string.m5_reply_in_app),{},readOnly=true,modifier=Modifier.fillMaxWidth().padding(vertical=8.dp))
    Text(stringResource(R.string.m5_your_message),style=T.Emphasis);OutlinedTextField(message,setMessage,placeholder={Text(stringResource(R.string.trip_support_hint))},enabled=!busy,modifier=Modifier.fillMaxWidth().height(156.dp).padding(vertical=8.dp),supportingText={Text("${message.length} / 1000")})
    Surface(color=C.Pale,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth().padding(vertical=16.dp)){Row(Modifier.padding(14.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){Icon(I.Shield,null,tint=C.Blue);Text(stringResource(R.string.m5_sensitive_notice),style=T.Tag)}}
    Spacer(Modifier.height(20.dp));IdentityButton(R.string.trip_send_message,!busy&&message.trim().length>=5,send)
}

@Composable internal fun ClosureFlow(repo:IdentityRepository,sessionLost:()->Unit,close:()->Unit){
    var reason by remember{mutableStateOf("")};var code by remember{mutableStateOf("")};var proof by remember{mutableStateOf<ClosureProof?>(null)};var deadline by remember{mutableLongStateOf(0)};var now by remember{mutableLongStateOf(android.os.SystemClock.elapsedRealtime())};var confirmed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf<IdentityError?>(null)};val scope=rememberCoroutineScope()
    fun run(action:suspend()->Unit){if(busy)return;busy=true;error=null;scope.launch{try{action()}catch(e:IdentityException){if(sessionError(e.reason))sessionLost()else error=e.reason}finally{busy=false}}}
    LaunchedEffect(proof){while(proof!=null){now=android.os.SystemClock.elapsedRealtime();delay(1000)}}
    BackHandler(onBack=close)
    IdentityPage(R.string.m5_close_account,close){Text(stringResource(R.string.m5_close_title),style=T.Title,color=C.Error);Text(stringResource(R.string.m5_close_body),style=T.Supporting,color=C.Muted,modifier=Modifier.padding(vertical=16.dp));LocalError(error)
        OutlinedTextField(reason,{if(it.length<=1000)reason=it},label={Text(stringResource(R.string.m5_close_reason))},enabled=!busy,modifier=Modifier.fillMaxWidth())
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirmed,{confirmed=it},enabled=!busy);Text(stringResource(R.string.m5_close_confirm),style=T.Supporting)}
        val current=proof;val expired=now>=deadline
        if(current==null||expired){IdentityButton(R.string.m5_send_code,!busy&&confirmed&&reason.trim().length>=10){run{proof=repo.closureProof();deadline=android.os.SystemClock.elapsedRealtime()+requireNotNull(proof).challenge.seconds*1000;now=android.os.SystemClock.elapsedRealtime();code=""}}}
        else{OutlinedTextField(code,{if(it.length<=6&&it.all(Char::isDigit))code=it},label={Text(stringResource(R.string.m5_code))},enabled=!busy,modifier=Modifier.fillMaxWidth());Text(stringResource(R.string.m5_code_time,((deadline-now)/1000).coerceAtLeast(0)),style=T.Supporting,color=C.Muted);Spacer(Modifier.height(16.dp));Button(onClick={run{repo.closeAccount(current,code,reason.trim());sessionLost()}},enabled=!busy&&confirmed&&code.length==6&&reason.trim().length>=10&&!expired,colors=ButtonDefaults.buttonColors(containerColor=C.Error),modifier=Modifier.fillMaxWidth().height(56.dp),shape=RoundedCornerShape(16.dp)){Text(stringResource(R.string.m5_close_account))}}
    }
}
