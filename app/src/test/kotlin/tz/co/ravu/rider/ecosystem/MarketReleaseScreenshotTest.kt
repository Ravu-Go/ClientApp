package tz.co.ravu.rider.ecosystem

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import tz.co.ravu.rider.R
import tz.co.ravu.rider.identity.IdentityPage
import tz.co.ravu.rider.designsystem.RavuTheme
import java.time.Instant

@RunWith(Parameterized::class)
class MarketReleaseScreenshotTest(private val width:Int,private val height:Int,private val language:String,private val scale:Float){
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(screenWidth=width*3,screenHeight=height*3,density=Density.XXHIGH,xdpi=480,ydpi=480,locale=language,fontScale=scale),maxPercentDifference=0.1)
    @Test fun marketplace()=paparazzi.snapshot(name="marketplace"){
        RavuTheme{MarketPage(language,{},{}){
            val partners=listOf(Partner("1","Example Cafe","restaurants","Dar es Salaam",null),Partner("2","Example Grocery","stores","Dar es Salaam",null),Partner("3","Example Pharmacy","pharmacies","Dar es Salaam",null))
            val offers=partners.map{Offer(it.id,it.id,"Example offer","Illustrative terms",Instant.parse("2099-01-01T00:00:00Z"))}
            MarketDirectoryContent(partners,offers,"",{},{},{},{},{},{})
        }}
    }
    companion object{
        @JvmStatic @Parameterized.Parameters(name="{0}x{1}_{2}_{3}")
        fun cases()=listOf(arrayOf<Any>(393,852,"en",1f),arrayOf<Any>(360,640,"sw",1f),arrayOf<Any>(430,932,"en",2f),arrayOf<Any>(393,1476,"en",1f))
    }
}
