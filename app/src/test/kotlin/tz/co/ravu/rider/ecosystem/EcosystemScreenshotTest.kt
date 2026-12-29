package tz.co.ravu.rider.ecosystem

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import tz.co.ravu.rider.R
import tz.co.ravu.rider.identity.IdentityPage
import tz.co.ravu.rider.designsystem.RavuTheme

class EcosystemScreenshotTest {
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(screenWidth=1179,screenHeight=2556,density=Density.XXHIGH,xdpi=480,ydpi=480,locale="en"),maxPercentDifference=0.1)
    @Test fun categories()=paparazzi.snapshot(name="services"){RavuTheme{IdentityPage(R.string.services,{}){
        CategoryTile("building_consultation",Modifier.fillMaxWidth()){}
        Spacer(Modifier.height(16.dp))
        CategoryTile("towing_recovery",Modifier.fillMaxWidth()){}
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(16.dp)){
                CompactCategory("salon",Modifier.height(115.dp)){}
                CompactCategory("electrical",Modifier.height(115.dp)){}
            }
            CompactCategory("plumbing",Modifier.weight(1f).height(246.dp)){}
        }
        Spacer(Modifier.height(16.dp));CategoryTile("babysitting",Modifier.fillMaxWidth()){}
    }}}
}
