package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;
import com.swishai.mobile.AnalysisEngine.*;

public class HoopFocusTest {
    @Test public void earlyNearVerticalFlightLeavesRoomAboveOldCropBoundary(){var h=new Detection(3,.8f,220,153,259,188);var p=List.of(new Point(1,279,163));var old=HoopFocus.choose(h,p,1.1,640,480,1);var live=HoopFocus.chooseLive(h,p,1.1,640,480,1);assertNotNull(live);assertTrue(live.top()<old.top());assertTrue(live.top()<=65);assertTrue(live.bottom()>=h.y2());assertNull(HoopFocus.chooseLive(h,p,1.1,640,480,3));}
    @Test public void ascendingCropCoversPredictedHeadroomAndStaysBounded(){var h=new Detection(3,.8f,220,153,259,188);var p=List.of(new Point(1,279,163),new Point(1.2,258,98));var r=HoopFocus.chooseLive(h,p,1.3,640,480,1);assertNotNull(r);assertTrue(r.top()<=40);assertTrue(r.top()>=0&&r.bottom()<=480);assertTrue(r.width()*r.height()<=.65*640*480);}
    @Test public void liveReacquisitionKeepsPeriodicFullScan(){assertNotNull(HoopFocus.chooseLive(new Detection(3,.8f,190,100,224,132),List.of(),1,640,360,1));assertNull(HoopFocus.chooseLive(hoop,List.of(),1,640,480,3));}
    @Test public void missingHoopSearchAlternatesOverlappingRegions(){var left=HoopFocus.chooseLive(null,List.of(),1,640,360,1);var right=HoopFocus.chooseLive(null,List.of(),1,640,360,2);assertEquals(0,left.left());assertEquals(640,right.right());assertTrue(left.right()>right.left());assertNull(HoopFocus.chooseLive(null,List.of(),1,640,360,3));var bottom=HoopFocus.chooseLive(null,List.of(),1,360,640,2);assertEquals(640,bottom.bottom());assertEquals(360,bottom.right());}
    private final Detection hoop=new Detection(3,.8f,520,150,560,210);
    @Test public void approachingBallAndHoopStayInsideCrop(){Point b=new Point(1,500,120);HoopFocus.Region r=HoopFocus.choose(hoop,List.of(b),1.1,640,480,1);assertNotNull(r);assertTrue(r.left()<=b.x()&&r.top()<=b.y());assertTrue(r.right()>=hoop.x2()&&r.bottom()>=hoop.y2());assertTrue(r.width()*r.height()<640*480*.65);}
    @Test public void periodicFullScanIsMandatory(){assertNull(HoopFocus.choose(hoop,List.of(new Point(1,500,120)),1.1,640,480,3));}
    @Test public void staleOrDistantBallDoesNotLockFocus(){assertNull(HoopFocus.choose(hoop,List.of(new Point(1,500,120)),1.5,640,480,1));assertNull(HoopFocus.choose(hoop,List.of(new Point(1,100,120)),1.1,640,480,1));assertNull(HoopFocus.choose(null,List.of(new Point(1,500,120)),1.1,640,480,1));}
    @Test public void restoreUsesOffsetWithoutChangingScaleOrConfidence(){HoopFocus.Region r=new HoopFocus.Region(200,50,400,250);Detection d=r.restore(new Detection(0,.7f,10,20,30,40));assertEquals(210,d.x1(),0);assertEquals(70,d.y1(),0);assertEquals(230,d.x2(),0);assertEquals(90,d.y2(),0);assertEquals(.7f,d.confidence(),0);}
    @Test public void portraitEdgeCropNeverLeavesImage(){Detection h=new Detection(3,.8f,440,20,478,80);HoopFocus.Region r=HoopFocus.choose(h,List.of(new Point(1,440,10)),1.1,480,640,1);assertNotNull(r);assertTrue(r.left()>=0&&r.top()>=0&&r.right()<=480&&r.bottom()<=640);}
}
