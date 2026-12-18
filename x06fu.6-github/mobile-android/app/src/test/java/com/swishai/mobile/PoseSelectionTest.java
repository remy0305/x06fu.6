package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

public class PoseSelectionTest {
    private List<Joint> pose(){List<Joint> p=new ArrayList<>(Collections.nCopies(33,new Joint(0,0,0)));p.set(11,new Joint(80,200,1));p.set(13,new Joint(70,230,1));p.set(15,new Joint(60,260,1));p.set(12,new Joint(100,200,1));p.set(14,new Joint(130,150,1));p.set(16,new Joint(140,100,1));p.set(23,new Joint(80,300,1));p.set(24,new Joint(100,300,1));return p;}
    @Test public void poseRunsOnlyWhenOneDisplayNeedsIt(){assertFalse(PoseSelection.needsPose(false,false));assertTrue(PoseSelection.needsPose(true,false));assertTrue(PoseSelection.needsPose(false,true));assertTrue(PoseSelection.needsPose(true,true));}
    @Test public void raisedRightArmIsChosen(){List<Joint> p=pose();Arm a=PoseSelection.select(List.of(p),List.of());assertNotNull(a);assertEquals(p.get(16),a.wrist());}
    @Test public void leftHandNearBallIsChosen(){List<Joint> p=pose();Detection b=new Detection(0,.9f,55,255,65,265);Arm a=PoseSelection.select(List.of(p),List.of(b));assertNotNull(a);assertEquals(p.get(15),a.wrist());}
    @Test public void unreliableJointsNeverCreateAngles(){List<Joint> p=pose();p.set(16,new Joint(140,100,.2f));p.set(15,new Joint(60,260,.2f));assertNull(PoseSelection.select(List.of(p),List.of()));}
    @Test public void ambiguousSidesAreUnknown(){List<Joint> p=pose();p.set(11,p.get(12));p.set(13,p.get(14));p.set(15,p.get(16));assertNull(PoseSelection.select(List.of(p),List.of()));}
    @Test public void normalAnglesAndFlightAngleRemainSeparate(){AnalysisEngine e=new AnalysisEngine();e.elbow=135.;e.forearm=45.;assertTrue(LiveReadout.angles(e).contains("135.0°"));assertTrue(LiveReadout.angles(e).contains("45.0°"));assertTrue(LiveReadout.angles(e).contains("離手瞬間：無法確認"));}
    @Test public void confirmedReleaseIsKeptWithoutInventingFlightAngle(){AnalysisEngine e=new AnalysisEngine();Shot shot=new Shot(1,0,"test");shot.releaseTime=0.;shot.elbow=160.;shot.forearm=65.;e.shots.add(shot);String text=LiveReadout.angles(e);assertTrue(text.contains("160.0°"));assertTrue(text.contains("球路估計角度：無法確認"));shot.trajectory=50.;assertTrue(LiveReadout.angles(e).contains("畫面中的估計角度 50.0°"));}
    @Test public void unknownNumericValuesNeverShowNan(){assertEquals("無法確認",LiveReadout.format(null));assertEquals("無法確認",LiveReadout.format(Double.NaN));}
    @Test public void occludedBallIsUnknownNotMiss(){AnalysisEngine e=new AnalysisEngine();e.debug.above=new Point(0,150,60);e.debug.ballDetected=false;assertEquals("無法確認",LiveReadout.state(e));assertEquals(0,e.made);}
    @Test public void missingHoopCannotClaimMade(){AnalysisEngine e=new AnalysisEngine();e.debug.ballDetected=true;e.debug.hoop=null;assertEquals("無法確認",LiveReadout.state(e));}
    @Test public void freshMissDoesNotShowPreviousMade(){AnalysisEngine e=new AnalysisEngine();e.state="確認進球";e.debug.result="MISS";assertEquals("未進",LiveReadout.state(e));}
    @Test public void nonFiniteCoordinatesNeverCreateAngles(){Arm arm=new Arm(new Joint(Float.NaN,0,1),new Joint(10,10,1),new Joint(20,0,1));assertNull(AnalysisEngine.elbowAngle(arm));assertNull(AnalysisEngine.forearmAngle(arm));}
}
