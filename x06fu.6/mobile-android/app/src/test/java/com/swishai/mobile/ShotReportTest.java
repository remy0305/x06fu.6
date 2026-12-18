package com.swishai.mobile;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShotReportTest {
    static ShotReport.Row row(int id,String outcome,Double knee,Double dip,Double elbow){
        return new ShotReport.Row(id,id,outcome,new ShotPose.Metrics(knee,dip,elbow,60.0,1.3));
    }
    @Test public void shallowKneeOnMissesIsTheTakeaway(){
        List<ShotReport.Row> rows=List.of(row(1,ShotReport.MADE,112.0,.62,165.0),row(2,ShotReport.MADE,116.0,.64,166.0),
            row(3,ShotReport.MISSED,130.0,.60,164.0),row(4,ShotReport.MISSED,128.0,.63,165.0));
        assertTrue(ShotReport.summary(rows).contains("膝蓋"));
        String note=ShotReport.note(rows.get(2),ShotReport.baseline(rows));
        assertTrue(note,note.contains("膝蓋蹲得比較淺"));
    }
    @Test public void tooFewShotsSaysSo(){
        List<ShotReport.Row> rows=List.of(row(1,ShotReport.MADE,112.0,.62,165.0),row(2,ShotReport.MISSED,130.0,.60,164.0));
        assertTrue(ShotReport.summary(rows).contains("2 球以上"));
        assertTrue(ShotReport.note(rows.get(1),ShotReport.baseline(rows)).contains("少於 2 球"));
    }
    @Test public void missingPoseIsExplainedNotInvented(){
        ShotReport.Row empty=new ShotReport.Row(1,1,ShotReport.MISSED,ShotPose.Metrics.NONE);
        assertTrue(ShotReport.note(empty,ShotReport.baseline(List.of(empty))).contains("沒有姿勢數據"));
    }
    @Test public void unsureShotsAreNotInEitherAverage(){
        List<ShotReport.Row> rows=List.of(row(1,ShotReport.UNSURE,100.0,.5,150.0),row(2,ShotReport.MADE,112.0,.6,165.0));
        assertNull(ShotReport.baseline(rows).knee());
    }
}
