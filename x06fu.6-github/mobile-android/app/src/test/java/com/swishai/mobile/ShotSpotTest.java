package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class ShotSpotTest {
    static ShotSpot.Spot at(double x,double y){return new ShotSpot.Spot(x,y);}
    @Test public void directionsFollowSketch(){
        assertEquals(1,ShotSpot.direction(at(-5,1)));   // 左側底線
        assertEquals(2,ShotSpot.direction(at(-3,4.5))); // 左 45°
        assertEquals(3,ShotSpot.direction(at(0,5.8)));  // 罰球線
        assertEquals(4,ShotSpot.direction(at(3,4.5)));
        assertEquals(5,ShotSpot.direction(at(5,1)));
    }
    @Test public void ranges(){
        assertEquals(0,ShotSpot.range(at(0,2.5)));      // 籃下
        assertEquals(1,ShotSpot.range(at(0,5.8)));      // 罰球線
        assertEquals(2,ShotSpot.range(at(0,9)));        // 正面三分
        assertEquals(2,ShotSpot.range(at(-6.8,1)));     // 底角三分
        assertEquals(1,ShotSpot.range(at(-6.0,1)));     // 底角三分線內
    }
    @Test public void statsGroupByZone(){
        List<ShotSpot.ZoneStat> z=ShotSpot.stats(Arrays.asList(at(0,5.8),at(0,5.9),null,at(5,1)),Arrays.asList(true,false,true,true));
        assertEquals(2,z.size());assertEquals(31,z.get(0).zone());assertEquals(2,z.get(0).shots());assertEquals(1,z.get(0).made());
        assertEquals("3 號位・中距離",ShotSpot.label(at(0,5.8)));
    }
    @Test public void clampsOutsideCourt(){ShotSpot.Spot s=at(-20,99);assertEquals(-7.5,s.x(),0);assertEquals(14,s.y(),0);}
}
