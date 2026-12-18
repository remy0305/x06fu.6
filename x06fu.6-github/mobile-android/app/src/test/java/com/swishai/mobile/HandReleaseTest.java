package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

public class HandReleaseTest {
    private Arm arm(float s){return new Arm(new Joint(100*s,260*s,1),new Joint(100*s,220*s,1),new Joint(100*s,170*s,1));}
    private Detection hoop(float s){return new Detection(3,.8f,200*s,40*s,260*s,70*s);}
    private Detection ball(float x,float y,float s){return new Detection(0,.8f,(x-5)*s,(y-5)*s,(x+5)*s,(y+5)*s);}
    private void observe(AnalysisEngine e,float x,float y,double t,float s,Arm a){e.update(List.of(hoop(s),ball(x,y,s)),a,t,(int)(500*s),(int)(500*s));}
    @Test public void raisedHeldThenSeparatedCountsAtBothResolutions(){for(float s:new float[]{1,2}){
        AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,s,arm(s));observe(e,120,110,.1,s,arm(s));assertEquals(0,e.shots.size());
        observe(e,140,60,.2,s,arm(s));assertEquals(1,e.shots.size());assertEquals("HAND_RELEASE",e.shots.get(0).source);
        assertEquals(0,e.shots.get(0).releaseTime,0);assertEquals(.2,e.shots.get(0).confirmedAt,0);assertNotNull(e.release.elbow);assertEquals(0,e.made);
        observe(e,160,20,.3,s,arm(s));observe(e,180,-10,.4,s,arm(s));assertEquals(1,e.shots.size());assertNotNull(e.shots.get(0).trajectory);
    }}
    @Test public void noHeldObservationCannotCount(){AnalysisEngine e=new AnalysisEngine();observe(e,120,120,0,1,arm(1));observe(e,140,90,.1,1,arm(1));assertEquals(0,e.shots.size());}
    @Test public void movingAwayFromRimCannotCount(){AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,1,arm(1));observe(e,80,120,.1,1,arm(1));observe(e,60,90,.2,1,arm(1));assertEquals(0,e.shots.size());}
    @Test public void loweringBallCannotCount(){AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,1,arm(1));observe(e,120,220,.1,1,arm(1));observe(e,140,240,.2,1,arm(1));assertEquals(0,e.shots.size());}
    @Test public void missingPoseAndPauseDiscardHeldEvidence(){for(boolean pause:new boolean[]{false,true}){AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,1,arm(1));if(pause)e.clearTemporal();else e.update(List.of(hoop(1)),null,.05,500,500);observe(e,120,120,.1,1,arm(1));observe(e,140,90,.2,1,arm(1));assertEquals(0,e.shots.size());}}
    @Test public void armMotionWithoutBallRiseCannotCount(){AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,1,arm(1));Arm moved=new Arm(new Joint(100,260,1),new Joint(150,220,1),new Joint(180,170,1));observe(e,100,170,.1,1,moved);observe(e,100,170,.2,1,moved);assertEquals(0,e.shots.size());}
    @Test public void slowGapCannotConfirmRelease(){AnalysisEngine e=new AnalysisEngine();observe(e,100,170,0,1,arm(1));observe(e,120,120,.7,1,arm(1));observe(e,140,90,.8,1,arm(1));assertEquals(0,e.shots.size());}
}
