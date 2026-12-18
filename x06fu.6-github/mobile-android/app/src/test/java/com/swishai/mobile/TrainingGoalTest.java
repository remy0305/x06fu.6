package com.swishai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class TrainingGoalTest {
    @Test public void manualHasNoAutomaticBoundary(){assertFalse(new TrainingGoal(0,0,0,true).reached(100,80,900000));}
    @Test public void anyAndAllIgnoreUnsetGoals(){
        TrainingGoal all=new TrainingGoal(20,10,0,true),any=new TrainingGoal(20,10,0,false);
        assertFalse(all.reached(20,9,999999));assertTrue(any.reached(20,9,0));assertTrue(all.reached(20,10,0));
        assertTrue(new TrainingGoal(0,0,60,true).reached(0,0,60000));assertFalse(new TrainingGoal(0,0,60,true).reached(0,0,59999));
    }
    @Test public void pauseExcludedAndBoundaryOnlyOnce(){
        TrainingProgress p=new TrainingProgress(new TrainingGoal(0,0,5,true));
        p.running(true,1000);p.running(false,3000);assertEquals(2000,p.elapsed(10000));
        p.running(true,10000);assertFalse(p.observe(4,2,12999));assertTrue(p.observe(4,2,13000));
        assertEquals(5000,p.reachedMs());assertEquals(4,p.beforeShots());assertEquals(2,p.beforeMade());
        assertFalse(p.observe(20,12,20000));assertEquals(4,p.beforeShots());assertEquals(12000,p.elapsed(20000));
    }
    @Test public void repeatedRenderDoesNotRestartClock(){TrainingProgress p=new TrainingProgress(new TrainingGoal(1,0,0,true));p.running(true,100);p.running(true,500);assertEquals(900,p.elapsed(1000));assertTrue(p.observe(1,0,1000));p.running(false,1000);p.running(false,2000);assertEquals(900,p.elapsed(9000));}
    @Test(expected=IllegalArgumentException.class) public void rejectsNegativeGoals(){new TrainingGoal(-1,0,0,true);}
    @Test(expected=IllegalArgumentException.class) public void rejectsExcessiveTime(){new TrainingGoal(0,0,86401,true);}
}
