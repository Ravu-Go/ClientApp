package tz.co.ravu.rider.booking

import org.junit.Assert.*
import org.junit.Test

class ForegroundLocationTest {
    @Test fun acceptsFreshBoundedCoordinates(){
        assertNotNull(freshCoordinates(-6.8,39.2,1000,30f))
        assertNotNull(freshCoordinates(-6.8,39.2,2000,750f))
    }
    @Test fun rejectsStaleInaccurateOrInvalidFixes(){
        assertNull(freshCoordinates(-6.8,39.2,30001,30f))
        assertNull(freshCoordinates(-6.8,39.2,-1,30f))
        assertNull(freshCoordinates(-6.8,39.2,1000,1001f))
        assertNull(freshCoordinates(Double.NaN,39.2,1000,30f))
        assertNull(freshCoordinates(-6.8,181.0,1000,30f))
    }
}
