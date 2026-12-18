package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

public class BallArcTest {
    @Test public void alignedShortFlightDoesNotNeedHorizontalApproach(){var h=new Detection(3,.8f,100,100,200,200);assertNotNull(BallArc.shortApproach(List.of(new Point(0,150,180),new Point(.14,153,100),new Point(.28,148,60)),h));}
    @Test public void alignedStraightPassAndDistantVerticalMotionAreRejected(){var h=new Detection(3,.8f,100,100,200,200);assertNull(BallArc.shortApproach(List.of(new Point(0,150,180),new Point(.14,153,120),new Point(.28,148,60)),h));assertNull(BallArc.shortApproach(List.of(new Point(0,400,180),new Point(.14,400,100),new Point(.28,400,60)),h));}
    @Test public void alignedShotCanCountWithoutPoseOrInventedAngle(){AnalysisEngine e=new AnalysisEngine();var h=new Detection(3,.8f,100,100,200,200);int i=0;for(float y:new float[]{180,100,60}){e.update(List.of(h,new Detection(0,.8f,145,y-5,155,y+5)),null,i++*.14,500,500);}assertEquals(1,e.shots.size());assertEquals("SHORT_HOOP_APPROACH",e.shots.get(0).source);assertNull(e.shots.get(0).trajectory);assertEquals(0,e.made);}
    @Test public void threeRisingRimHeightPointsCanEstablishShortAttempt(){var h=new Detection(3,.8f,195,99,229,131);var points=List.of(new Point(0,287,140),new Point(.1,274,119),new Point(.167,265,108));assertNotNull(BallArc.shortApproach(points,h));}
    @Test public void approachEndingTooLowOrApexBelowHoopIsNotShot(){var h=new Detection(3,.8f,195,99,229,131);
        assertNull(BallArc.shortApproach(List.of(new Point(0,287,180),new Point(.1,274,159),new Point(.167,265,148)),h));
        assertNull(BallArc.shortApproach(List.of(new Point(0,287,125),new Point(.1,274,116),new Point(.2,265,114)),h));
    }
    @Test public void shortNearHoopApproachHasThreeObservedPoints(){assertNotNull(BallArc.shortApproach(List.of(new Point(0,320,180),new Point(.14,260,100),new Point(.28,200,60)),new Detection(3,.8f,100,100,200,200)));}
    @Test public void shortApproachRejectsStraightPassAndMotionAway(){var h=new Detection(3,.8f,100,100,200,200);assertNull(BallArc.shortApproach(List.of(new Point(0,320,180),new Point(.14,260,120),new Point(.28,200,60)),h));assertNull(BallArc.shortApproach(List.of(new Point(0,160,180),new Point(.14,220,100),new Point(.28,280,60)),h));}
    @Test public void shortApproachRejectsOcclusionAndJitter(){var h=new Detection(3,.8f,100,100,200,200);assertNull(BallArc.shortApproach(List.of(new Point(0,320,180),new Point(.5,260,100),new Point(.7,200,60)),h));assertNull(BallArc.shortApproach(List.of(new Point(0,160,80),new Point(.14,158,79),new Point(.28,155,80)),h));}
    @Test public void flightFirstSeenAboveHoopStillCounts(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<6;i++){double t=i*.08;p.add(new Point(t,(float)(100+70*t),(float)(80-220*t+200*t*t)));}assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void fiveIrregularSamplesCanConfirm(){ArrayList<Point> p=new ArrayList<>();for(double t:new double[]{0,.09,.17,.30,.41})p.add(new Point(t,(float)(50+100*t),(float)(300-600*t+300*t*t)));assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void heldBallPrefixDoesNotHideFlight(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<4;i++)p.add(new Point(-.4+i*.1,50,300));p.addAll(points(300));assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void rejectionReasonExplainsMissingHoop(){assertTrue(BallArc.assess(points(300),null,500,500).reason().contains("籃框"));}
    private final Detection hoop=new Detection(3,.9f,100,100,200,140);
    private ArrayList<Point> points(double acceleration){
        ArrayList<Point> p=new ArrayList<>();for(int i=0;i<8;i++){double t=i*.1;p.add(new Point(t,(float)(50+100*t),(float)(300-600*t+acceleration*t*t)));}return p;
    }
    @Test public void upwardParabolaProvidesEvidenceWithoutPose(){BallArc.Evidence e=BallArc.fit(points(300),hoop,500,500);assertNotNull(e);assertEquals(Math.toDegrees(Math.atan2(600,100)),e.angle(),.01);}
    @Test public void straightLineIsNotAParabola(){assertNull(BallArc.fit(points(0),hoop,500,500));}
    @Test public void wrongCurvatureRejected(){assertNull(BallArc.fit(points(-300),hoop,500,500));}
    @Test public void insufficientFramesRejected(){assertNull(BallArc.fit(points(300).subList(0,3),hoop,500,500));}
    @Test public void fourRisingSamplesCanConfirm(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<4;i++){double t=i*.15;p.add(new Point(t,(float)(50+100*t),(float)(300-600*t+300*t*t)));}assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void smallerVisibleRiseCanConfirm(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<4;i++){double t=i*.07;p.add(new Point(t,(float)(100+20*t),(float)(80-80*t+80*t*t)));}assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void nearlyStationaryJitterStillRejected(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<4;i++)p.add(new Point(i*.07,120,80-i));assertNull(BallArc.fit(p,hoop,500,500));}
    @Test public void insufficientTimeRejected(){ArrayList<Point> p=points(300);p.replaceAll(q->new Point(q.t()/5,q.x(),q.y()));assertNull(BallArc.fit(p,hoop,500,500));}
    @Test public void modestRiseWithWeakerCurvatureAccepted(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<4;i++){double t=i*.07;p.add(new Point(t,(float)(100+20*t),(float)(80-70*t+70*t*t)));}assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void shortOcclusionWithinContinuousFlightAccepted(){ArrayList<Point> p=new ArrayList<>();for(double t:new double[]{0,.1,.5,.6})p.add(new Point(t,(float)(50+100*t),(float)(300-600*t+300*t*t)));assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void gapRejected(){ArrayList<Point> p=points(300);p.set(4,new Point(.65,p.get(4).x(),p.get(4).y()));assertNull(BallArc.fit(p,hoop,500,500));}
    @Test public void jitterRejected(){ArrayList<Point> p=points(300);for(int i=0;i<p.size();i++){Point q=p.get(i);p.set(i,new Point(q.t(),q.x()+(i%2==0?60:-60),q.y()));}assertNull(BallArc.fit(p,hoop,500,500));}
    @Test public void cleanFourPointSuffixCanRecoverAfterOutlier(){ArrayList<Point> p=points(300);p.set(3,new Point(.3,150,40));assertNotNull(BallArc.fit(p,hoop,500,500));}
    @Test public void dribbleBelowHoopRejected(){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<8;i++){double t=i*.1;p.add(new Point(t,150,(float)(400-200*t+200*t*t)));}assertNull(BallArc.fit(p,hoop,500,500));}
    @Test public void missingHoopIsUnconfirmed(){assertNull(BallArc.fit(points(300),null,500,500));}
    @Test public void continuousFlightOnlyCountsOnce(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<19;i++){double t=i*.1;float x=(float)(50+100*t),y=(float)(300-600*t+300*t*t);e.update(List.of(hoop,new Detection(0,.9f,x-5,y-5,x+5,y+5)),null,t,500,500);}assertEquals(1,e.shots.size());assertEquals("BALL_ARC",e.shots.get(0).source);assertNull(e.shots.get(0).releaseTime);}
}
