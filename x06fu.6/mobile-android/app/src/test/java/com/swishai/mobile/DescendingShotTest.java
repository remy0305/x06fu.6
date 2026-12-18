package com.swishai.mobile;
import org.junit.Test;import static org.junit.Assert.*;import java.util.*;import com.swishai.mobile.AnalysisEngine.*;
public class DescendingShotTest {
    private final Detection hoop=new Detection(3,.8f,100,100,200,200);
    private List<Point> points(float... ys){ArrayList<Point> p=new ArrayList<>();for(int i=0;i<ys.length;i++)p.add(new Point(i*.2,150,ys[i]));return p;}
    @Test public void descendingAboveCountsWithoutRiseOrCurvature(){assertNotNull(DescendingShot.evidence(points(50,65,80),hoop));}
    @Test public void descentMayFinishBelowRim(){assertNotNull(DescendingShot.evidence(points(80,115,160),hoop));}
    @Test public void belowRimDoesNotCount(){assertNull(DescendingShot.evidence(points(125,140,160),hoop));}
    @Test public void oneFallingStepAndJitterDoNotCount(){assertNull(DescendingShot.evidence(points(80,60,90),hoop));assertNull(DescendingShot.evidence(points(50,52,54),hoop));}
    @Test public void occludedOrMissingHoopDoesNotCount(){assertNull(DescendingShot.evidence(List.of(new Point(0,150,50),new Point(.7,150,65),new Point(.9,150,80)),hoop));assertNull(DescendingShot.evidence(points(50,65,80),null));}
    @Test public void continuousDescentCountsOnceAndHasNoReleaseAngle(){AnalysisEngine e=new AnalysisEngine();for(int i=0;i<10;i++){float y=30+i*10;e.update(List.of(hoop,new Detection(0,.9f,145,y-5,155,y+5)),null,i*.2,500,500);}assertEquals(1,e.shots.size());assertEquals("ABOVE_HOOP_DESCENDING",e.shots.get(0).source);assertNull(e.shots.get(0).trajectory);assertNull(e.shots.get(0).releaseTime);assertEquals(0,e.made);}
}
