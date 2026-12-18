package com.swishai.mobile;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class TrainingStatsTest {
    private TrainingStats.Result result(long player,String day,int shots,int made,String state,long deleted){return new TrainingStats.Result(1,player,0,0,day,shots,made,state,"訓練","",60000,new TrainingGoal(0,0,0,true),-1,0,0,"",deleted,false);}
    @Test public void aggregatesWeightedRateAndExcludesTrashOtherPlayersAndActive(){
        var days=TrainingStats.days(List.of(result(1,"2026-10-19",10,8,"saved",0),result(1,"2026-10-19",90,27,"saved",0),result(1,"2026-10-18",2,1,"interrupted",0),result(1,"2026-10-19",100,100,"saved",123),result(2,"2026-10-19",50,50,"saved",0),result(1,"2026-10-19",20,20,"active",0)),1);
        assertEquals(2,days.size());assertEquals("2026-10-19",days.get(0).date());assertEquals(100,days.get(0).shots());assertEquals(35,days.get(0).made());assertEquals(35,days.get(0).rate(),.001);assertEquals(2,days.get(0).sessions());
    }
    @Test public void editedTotalDrivesNewDay(){var days=TrainingStats.days(List.of(result(1,"2026-10-01",25,20,"saved",0)),1);assertEquals(80,days.get(0).rate(),.001);}
    @Test public void zeroShotTimedSessionStillHasHistory(){assertEquals(1,TrainingStats.days(List.of(result(1,"2026-10-19",0,0,"saved",0)),1).size());assertEquals(0,new TrainingStats.Day("today",1,0,0).rate(),0);}
    @Test public void comparesPercentagePoints(){assertTrue(TrainingStats.comparison(new TrainingStats.Day("a",1,10,3),new TrainingStats.Day("b",1,10,5)).contains("+20.0 個百分點"));}
    @Test public void editedCountsRecomputeAchievementWithoutInventingBoundary(){
        var correctedUp=new TrainingStats.Result(1,1,0,0,"2026-10-19",22,12,"saved","訓練","",60000,new TrainingGoal(20,0,0,true),-1,0,0,"",0,true);
        assertTrue(correctedUp.actualGoalReached());assertEquals(-1,correctedUp.reachedMs());
        var correctedDown=new TrainingStats.Result(1,1,0,0,"2026-10-19",10,4,"saved","訓練","",60000,new TrainingGoal(20,0,0,true),30000,20,8,"",0,true);
        assertFalse(correctedDown.actualGoalReached());assertEquals(30000,correctedDown.reachedMs());
    }
    @Test(expected=IllegalArgumentException.class) public void impossibleCountRejected(){result(1,"2026-10-19",1,2,"saved",0);}
}
