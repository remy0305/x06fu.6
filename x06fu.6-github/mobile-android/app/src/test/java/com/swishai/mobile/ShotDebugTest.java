package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;
public class ShotDebugTest {
    @Test public void longOcclusionEndingBesideHoopCannotDrawFalseCrossing(){ShotDebug d=new ShotDebug();Detection h=new Detection(3,.8f,195,99,229,131);
        d.update(List.of(h,new Detection(0,.8f,281,134,293,146)),h,0,true);
        d.update(List.of(h,new Detection(0,.8f,258,101,271,116)),h,.17,true);
        d.update(List.of(h,new Detection(0,.06f,232,80,248,97)),h,.33,true);
        assertFalse(d.update(List.of(h,new Detection(0,.63f,153,149,170,167)),h,1,true));
        assertEquals("UNKNOWN",d.result);assertTrue(d.reason.contains("occlusion"));assertFalse(d.exit);
    }
    @Test public void suddenBallSizeChangeCannotProveCrossing(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,95),hoop,.15,true);assertFalse(d.update(List.of(hoop,new Detection(0,.5f,195,375,225,405)),hoop,.3,true));assertEquals("UNKNOWN",d.result);assertTrue(d.reason.contains("identity"));}
    @Test public void weakLargeBlobCannotCompleteCrossing(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.1,true);d.update(scene(150,180),hoop,.2,true);assertFalse(d.update(List.of(hoop,new Detection(0,.07f,70,215,230,245)),hoop,.3,true));assertFalse(d.exit);assertNotEquals("MADE",d.result);}
    @Test public void weakSideObservationAfterMissingFramesCannotProveMake(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,90),hoop,.15,true);assertFalse(d.update(List.of(hoop,new Detection(0,.16f,225,375,235,385)),hoop,.45,true));assertEquals("UNKNOWN",d.result);assertTrue(d.reason.contains("weak"));}
    private ShotDebug curvedPrefix(){ShotDebug d=new ShotDebug();Detection h=new Detection(3,.8f,190,100,224,132);for(Point p:List.of(new Point(0,305,101),new Point(.13,284,89),new Point(.27,261,85)))d.update(List.of(h,new Detection(0,.8f,p.x()-5,p.y()-5,p.x()+5,p.y()+5)),h,p.t(),true);return d;}
    @Test public void observedParabolaBridgesSparseEntryWithoutInventedBall(){ShotDebug d=curvedPrefix();Detection h=new Detection(3,.8f,190,100,224,132);assertTrue(d.update(List.of(h,new Detection(0,.8f,212,124,222,134)),h,.7,true));assertTrue(d.entry&&d.center&&d.exit);assertTrue(d.reason.contains("parabola"));}
    @Test public void parabolaCannotConfirmWithoutObservedBelowOrWithSideDeparture(){Detection h=new Detection(3,.8f,190,100,224,132);ShotDebug absent=curvedPrefix();assertFalse(absent.update(List.of(h),h,.7,true));assertNotEquals("MADE",absent.result);ShotDebug side=curvedPrefix();assertFalse(side.update(List.of(h,new Detection(0,.8f,235,124,245,134)),h,.7,true));assertNotEquals("MADE",side.result);}
    @Test public void parabolaCannotBridgeLongOcclusion(){ShotDebug d=curvedPrefix();Detection h=new Detection(3,.8f,190,100,224,132);assertFalse(d.update(List.of(h,new Detection(0,.8f,212,124,222,134)),h,1,true));assertNotEquals("MADE",d.result);}
    @Test public void twoStrongRecentObservationsCanProveOrderedCrossing(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);assertTrue(d.update(scene(150,230),hoop,.2,true));assertTrue(d.entry&&d.center&&d.exit);assertTrue(d.reason.contains("Two reliable"));assertFalse(d.update(scene(150,240),hoop,.3,true));}
    @Test public void twoPointsWithLongGapAreNotEnough(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);assertFalse(d.update(scene(150,230),hoop,.6,true));assertNotEquals("MADE",d.result);}
    @Test public void twoWeakPointsCannotConfirmMake(){ShotDebug d=new ShotDebug();d.update(List.of(hoop,new Detection(0,.2f,145,55,155,65)),hoop,0,true);assertFalse(d.update(List.of(hoop,new Detection(0,.2f,145,225,155,235)),hoop,.2,true));}
    @Test public void confirmedCenterCanRecoverExitBeyondOldSearchBoundary(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.1,true);d.update(scene(150,180),hoop,.2,true);assertTrue(d.update(scene(150,500),hoop,.8,true));assertEquals("MADE",d.result);}
    @Test public void lateExitRecoveryIsUnconfirmed(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.1,true);d.update(scene(150,180),hoop,.2,true);assertFalse(d.update(scene(150,500),hoop,1.1,true));assertFalse(d.exit);}
    @Test public void farBelowObservationWithoutCenterCannotScore(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);assertFalse(d.update(scene(150,500),hoop,.3,true));assertFalse(d.exit);}
    @Test public void trackingLossDoesNotKeepNextShotInEntryOnlyRegion(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,160),hoop,.1,true);d.update(List.of(hoop),hoop,1.2,true);assertEquals("UNKNOWN",d.result);d.update(scene(350,60),hoop,2,true);assertEquals("ABOVE_HOOP",d.state);assertEquals(350,d.ball.x(),0);assertFalse(d.entry);}
    @Test public void missedShotDoesNotRestrictNextAboveObservation(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.1,true);d.update(scene(220,160),hoop,.2,true);assertEquals("MISS",d.result);d.update(scene(350,60),hoop,1,true);assertEquals("ABOVE_HOOP",d.state);assertFalse(d.entry);}
    @Test public void singleUpwardOutlierDoesNotCancelMake(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,160),hoop,.1,true);assertFalse(d.update(scene(150,130),hoop,.2,true));assertEquals("PENDING",d.result);assertTrue(d.update(scene(150,200),hoop,.3,true));assertEquals("MADE",d.result);}
    @Test public void bounceNeedsTwoConsistentUpwardPoints(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,160),hoop,.1,true);d.update(scene(150,130),hoop,.2,true);d.update(scene(150,120),hoop,.3,true);assertEquals("MISS",d.result);assertTrue(d.reason.contains("two observations"));}
    @Test public void departureAfterConfirmedExitDoesNotBecomeMiss(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,160),hoop,.1,true);assertTrue(d.update(scene(220,300),hoop,.2,true));assertEquals("MADE",d.result);}
    @Test public void sampledSegmentCanCrossAllLinesInOrder(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,70),hoop,.1,true);assertTrue(d.update(scene(150,230),hoop,.2,true));assertTrue(d.entry&&d.center&&d.exit);}
    @Test public void longOcclusionCannotBridgeToMade(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,70),hoop,.1,true);assertFalse(d.update(scene(150,230),hoop,1.2,true));assertEquals("UNKNOWN",d.result);}
    @Test public void widenedZoneStillRejectsSideDeparture(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,110),hoop,.1,true);d.update(scene(220,160),hoop,.2,true);assertEquals("MISS",d.result);}
    private final Detection hoop=new Detection(3,.8f,100,100,200,200);
    private List<Detection> scene(float x,float y){return List.of(hoop,new Detection(0,.8f,x-5,y-5,x+5,y+5));}
    @Test public void orderedCrossingsAndCooldown(){ShotDebug d=new ShotDebug();int made=0;float[] ys={60,95,160,220,225,230};for(int i=0;i<ys.length;i++)if(d.update(scene(150,ys[i]),hoop,i/30.,true))made++;
        assertEquals(1,made);assertEquals(List.of("BALL_DETECTED","ABOVE_HOOP","ENTERING_HOOP","INSIDE_HOOP","BELOW_HOOP","MADE"),d.history);assertTrue(d.exit);}
    @Test public void sideDepartureExplainsMiss(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.03,true);d.update(scene(220,160),hoop,.06,true);assertEquals("MISS",d.result);assertTrue(d.reason.contains("left scoring zone"));}
    @Test public void geometryDoesNotChaseBallDuringCrossing(){ShotDebug d=new ShotDebug();d.update(scene(150,60),hoop,0,true);d.update(scene(150,140),hoop,.1,true);Detection moving=new Detection(3,.8f,110,130,190,230);assertTrue(d.update(scene(150,200),moving,.2,true));assertEquals("MADE",d.result);assertEquals(100,d.hoop.y1(),0);}
    @Test public void overlapWithoutAboveCannotScore(){ShotDebug d=new ShotDebug();assertFalse(d.update(scene(150,160),hoop,0,true));assertFalse(d.update(scene(150,220),hoop,.03,true));assertEquals("PENDING",d.result);}
}
