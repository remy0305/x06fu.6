package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
public class LiveCameraMetricsTest {
    @Test public void measuresSeparateCameraInferenceAndDrawingRates(){
        LiveCameraMetrics m=new LiveCameraMetrics();
        for(int i=0;i<31;i++)m.capture(10+i/30.);
        m.complete(1_000_000_000L,1_200_000_000L,120);m.complete(1_500_000_000L,1_700_000_000L,130);m.complete(2_000_000_000L,2_200_000_000L,140);
        m.draw(1_000_000_000L,1_220_000_000L);m.draw(2_000_000_000L,2_220_000_000L);
        var s=m.sample();assertEquals(30,s.captureFps(),.001);assertEquals(2,s.analysisFps(),.001);assertEquals(1,s.overlayDrawFps(),.001);
        assertEquals(130,s.meanProcessingMs(),.001);assertEquals(200,s.meanCaptureToCompleteMs(),.001);assertEquals(220,s.meanCaptureToDrawMs(),.001);
    }
    @Test public void resetDoesNotMixDifferentAnalysisRuns(){LiveCameraMetrics m=new LiveCameraMetrics();m.capture(1);m.complete(1,10,5);m.draw(1,11);m.reset();assertEquals(0,m.sample().completed());assertEquals(0,m.sample().drawn());assertEquals(0,m.sample().analysisFps(),0);}
}
