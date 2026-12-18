package com.swishai.mobile;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import com.swishai.mobile.AnalysisEngine.Joint;

public class ShotPoseTest {
    /** A right-handed shooter: knee bends to `knee`°, then the right wrist rises to `wristY`. */
    static List<Joint> pose(double kneeDeg,float wristY,float conf){
        List<Joint> j=new ArrayList<>();for(int i=0;i<33;i++)j.add(new Joint(0,0,0));
        j.set(0,new Joint(100,60,conf));
        j.set(11,new Joint(90,100,conf));j.set(12,new Joint(110,100,conf));
        j.set(14,new Joint(120,80,conf));j.set(16,new Joint(122,wristY,conf));
        j.set(23,new Joint(92,180,conf));j.set(24,new Joint(108,180,conf));
        // knee at (108,240); ankle placed so hip-knee-ankle is kneeDeg
        double r=Math.toRadians(kneeDeg);
        j.set(26,new Joint(108,240,conf));j.set(25,new Joint(92,240,conf));
        float ax=(float)(108+60*Math.sin(r)),ay=(float)(240-60*Math.cos(r));
        j.set(28,new Joint(ax,ay,conf));j.set(27,new Joint(92,300,conf*0));
        return j;
    }
    @Test public void measuresDipReleaseAndElbow(){
        ShotPose p=new ShotPose();
        p.add(0.0,pose(170,120,.9f));p.add(0.25,pose(118,120,.9f));p.add(0.5,pose(150,90,.9f));p.add(0.75,pose(175,20,.9f));
        ShotPose.Metrics m=p.measure(1.2);
        assertEquals(118,m.knee(),1.5);
        assertEquals(.5,m.dipToRelease(),1e-6);
        assertNotNull(m.elbow());assertNotNull(m.forearm());
        assertEquals((100-20)/40.0,m.height(),1e-6);
    }
    @Test public void lowConfidenceIsNeverGuessed(){
        ShotPose p=new ShotPose();p.add(0,pose(120,20,.3f));
        assertTrue(p.measure(.5).empty());
    }
    @Test public void noSamplesNearShotGivesNothing(){
        ShotPose p=new ShotPose();p.add(0,pose(120,20,.9f));
        assertTrue(p.measure(10).empty());
    }
    @Test public void restartedClockClearsOldRound(){
        ShotPose p=new ShotPose();p.add(5,pose(100,20,.9f));p.add(1,pose(160,20,.9f));
        assertEquals(160,p.measure(1.2).knee(),1.5);
    }
}
