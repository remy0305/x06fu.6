package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
public class FramingAdviceTest {
    @Test public void missingRimIsSearching(){assertEquals(FramingAdvice.Level.SEARCHING,FramingAdvice.of(null,640,480).level());}
    @Test public void thresholdsUse640LongSide(){
        assertEquals(FramingAdvice.Level.TOO_FAR,FramingAdvice.of(15f,640,360).level());
        assertEquals(FramingAdvice.Level.USABLE,FramingAdvice.of(21f,640,360).level());
        assertEquals(FramingAdvice.Level.GOOD,FramingAdvice.of(30f,640,360).level());
        // A 1280-wide frame halves the normalised size.
        assertEquals(FramingAdvice.Level.TOO_FAR,FramingAdvice.of(30f,1280,720).level());
        assertEquals(15f,FramingAdvice.of(15f,480,640).rimPx(),.01f);
    }
    @Test public void invalidWidthIsSearching(){assertEquals(FramingAdvice.Level.SEARCHING,FramingAdvice.of(Float.NaN,640,480).level());assertEquals(FramingAdvice.Level.SEARCHING,FramingAdvice.of(10f,0,0).level());}
}
