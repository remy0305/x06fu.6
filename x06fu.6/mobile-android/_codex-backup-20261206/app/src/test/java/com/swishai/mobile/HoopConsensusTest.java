package com.swishai.mobile;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HoopConsensusTest {
    @Test public void stableLowConfidenceObservationsCanSpanSlowSearchCycles(){
        AnalysisEngine e=new AnalysisEngine();
        var rim=new AnalysisEngine.Detection(3,.25f,220,130,240,160);
        for(double t:new double[]{0,.8,1.6,2.4}) e.update(List.of(rim),null,t,640,480);
        assertNotNull(e.recentHoop(2.4));
    }
    @Test public void separatedOrInconsistentObservationsDoNotEstablishRim(){
        AnalysisEngine e=new AnalysisEngine();
        var rim=new AnalysisEngine.Detection(3,.25f,220,130,240,160);
        for(double t:new double[]{0,1.5,3,4.5}) e.update(List.of(rim),null,t,640,480);
        assertNull(e.recentHoop(4.5));
    }
}
