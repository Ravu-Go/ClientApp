package tz.co.ravu.rider.account

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import tz.co.ravu.rider.R
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.designsystem.RavuTheme
import tz.co.ravu.rider.identity.IdentityPage
import tz.co.ravu.rider.trip.*
import java.time.Instant

class AccountScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth=1179,screenHeight=2556,density=Density.XXHIGH,xdpi=480,ydpi=480,locale="en"),maxPercentDifference=0.1)
    private val start=PlacePoint("Mlimani City",-6.77,39.23)
    private val end=PlacePoint("Posta",-6.81,39.28)
    private val trip=ActiveTrip("9","completed",1,2,"7","Example driver",null,null,null,"share",start,end,listOf(start,end),null,null,null,4000,900)
    private val at=Instant.parse("2026-12-01T10:00:00Z")
    private val receipt=RideReceipt("9",6000,true,at,at,4000,900,840,"Example driver")
    @Test fun receipt()=paparazzi.snapshot(name="receipt"){RavuTheme{IdentityPage(R.string.m5_receipt,{}){ReceiptContent(trip,receipt,{},{})}}}
    @Test fun completion()=paparazzi.snapshot(name="completion"){RavuTheme{IdentityPage(R.string.m5_arrived,{}){CompletionContent(trip,receipt,5,{},"",{},emptySet(),{},false,false,{},{})}}}
    @Test fun history()=paparazzi.snapshot(name="history"){RavuTheme{IdentityPage(R.string.m5_view_receipt,{}){HistoryContent(listOf(TripSummary("9","completed","Posta","Mlimani City","share",6000,at,4000)),false,{},null,{})}}}
    @Test fun notifications()=paparazzi.snapshot(name="notifications"){RavuTheme{IdentityPage(R.string.m5_notice_preferences,{}){NoticeContent(listOf(AccountNotice("1","receipt","Trip completed","Your receipt is ready.",false,at,"9")),{}, {})}}}
    @Test fun support()=paparazzi.snapshot(name="support"){RavuTheme{IdentityPage(R.string.m5_send_message,{}){SupportForm("rider@example.invalid","ride_dispute",{},"",{},false,{})}}}
}
