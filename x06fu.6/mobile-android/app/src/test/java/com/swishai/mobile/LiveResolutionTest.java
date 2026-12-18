package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import com.swishai.mobile.AnalysisEngine.Detection;
public class LiveResolutionTest {
    private Detection hoop(float w,float h){return new Detection(3,.8f,100,100,100+w,100+h);}
    @Test public void largeHoopUsesFasterFullFrame(){assertEquals(416,LiveResolution.choose(512,hoop(40,39),false));}
    @Test public void smallHoopPreservesDetail(){assertEquals(512,LiveResolution.choose(512,hoop(24,36),false));}
    @Test public void noisySizeDoesNotOscillate(){assertEquals(416,LiveResolution.choose(416,hoop(34,30),false));assertEquals(512,LiveResolution.choose(512,hoop(34,30),false));}
    @Test public void crossingNeverResizes(){assertEquals(416,LiveResolution.choose(416,null,true));assertEquals(512,LiveResolution.choose(512,hoop(40,39),true));}
    @Test public void lostOrDistantHoopRestoresDetail(){assertEquals(512,LiveResolution.choose(416,null,false));assertEquals(512,LiveResolution.choose(416,hoop(28,36),false));}
}
