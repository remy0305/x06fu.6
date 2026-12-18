package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;
import com.swishai.mobile.AnalysisEngine.*;
public class BallAssociationTest {
    private AnalysisEngine nearRim(float confidence){AnalysisEngine e=new AnalysisEngine();e.update(List.of(new Detection(3,.8f,100,100,200,200),ball(confidence,150,140)),null,0,500,500);return e;}
    @Test public void strongFirstBallCanAcceptOneWeakerRisingPointNearRim(){AnalysisEngine e=nearRim(.8f);assertNotNull(e.updateBall(List.of(ball(.12f,151,90)),.25,500,500));assertEquals(2,e.trail.size());assertEquals(0,e.shots.size());}
    @Test public void weakSecondPointNeedsRimAndStrongFirstEvidence(){AnalysisEngine noRim=new AnalysisEngine();noRim.updateBall(List.of(ball(.8f,150,140)),0,500,500);assertNull(noRim.updateBall(List.of(ball(.12f,151,90)),.25,500,500));assertNull(nearRim(.2f).updateBall(List.of(ball(.12f,151,90)),.25,500,500));}
    @Test public void weakSecondPointCannotBeStaleDownwardOrDifferentSizedBlob(){assertNull(nearRim(.8f).updateBall(List.of(ball(.12f,151,90)),.5,500,500));assertNull(nearRim(.8f).updateBall(List.of(ball(.12f,151,160)),.25,500,500));assertNull(nearRim(.8f).updateBall(List.of(new Detection(0,.12f,140,80,160,100)),.25,500,500));}
    @Test public void reorderedFrameCannotExtendTrajectory(){AnalysisEngine e=moving();assertNull(e.updateBall(List.of(ball(.8f,105,190)),.05,500,500));assertEquals(2,e.trail.size());}
    private Detection ball(float conf,float x,float y){return new Detection(0,conf,x-2,y-2,x+2,y+2);}
    private AnalysisEngine moving(){AnalysisEngine e=new AnalysisEngine();e.updateBall(List.of(ball(.8f,100,200)),0,500,500);e.updateBall(List.of(ball(.8f,110,180)),.1,500,500);return e;}
    @Test public void weakBallCannotStartTrajectory(){AnalysisEngine e=new AnalysisEngine();assertNull(e.updateBall(List.of(ball(.1f,100,200)),0,500,500));assertTrue(e.trail.isEmpty());}
    @Test public void weakObservationCanContinueSupportedMotion(){AnalysisEngine e=moving();Point p=e.updateBall(List.of(ball(.1f,120,160)),.2,500,500);assertNotNull(p);assertEquals(120,p.x(),0);}
    @Test public void distantWeakObservationCannotContinue(){AnalysisEngine e=moving();assertNull(e.updateBall(List.of(ball(.1f,400,400)),.2,500,500));assertEquals(2,e.trail.size());}
    @Test public void predictionAvoidsBallAtOldPosition(){AnalysisEngine e=moving();Point p=e.updateBall(List.of(ball(.8f,120,160),ball(.8f,110,180)),.2,500,500);assertNotNull(p);assertEquals(120,p.x(),0);}
    @Test public void ambiguityDoesNotChooseArbitraryBall(){AnalysisEngine e=moving();assertNull(e.updateBall(List.of(ball(.8f,113,160),ball(.8f,127,160)),.2,500,500));}
    @Test public void weakTrackingCannotContinueIndefinitely(){AnalysisEngine e=moving();for(int i=2;i<=6;i++)assertNotNull(e.updateBall(List.of(ball(.1f,100+i*10,200-i*20)),i*.1,500,500));assertNull(e.updateBall(List.of(ball(.1f,180,40)),.8,500,500));}
}
