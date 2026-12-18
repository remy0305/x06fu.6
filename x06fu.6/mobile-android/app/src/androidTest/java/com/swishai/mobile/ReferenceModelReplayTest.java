package com.swishai.mobile;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import android.graphics.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

/** Real reference images through Android ONNX and the same live scoring engine, sampled at 6 FPS. */
@RunWith(AndroidJUnit4.class)
public class ReferenceModelReplayTest {
    private void verify(String name,int attempts)throws Exception{
        verify(name,attempts,new AnalysisEngine(),0);
    }
    private void verify(String name,int attempts,AnalysisEngine engine,double offset)throws Exception{
        verify(name,attempts,engine,offset,0);
    }
    private void verify(String name,int attempts,AnalysisEngine engine,double offset,int fixedInput)throws Exception{
        var instrumentation=InstrumentationRegistry.getInstrumentation();
        var assets=instrumentation.getContext().getAssets();int beforeShots=engine.shots.size(),beforeMade=engine.made;
        try(Detector detector=new Detector(instrumentation.getTargetContext());
            var reader=new BufferedReader(new InputStreamReader(assets.open(name+"/frames.tsv"),StandardCharsets.UTF_8));
            var trace=new PrintWriter(new OutputStreamWriter(new FileOutputStream(new File(instrumentation.getTargetContext().getFilesDir(),name+"-model-replay.tsv")),StandardCharsets.UTF_8))){
            detector.resolution=Detector.LIVE_RESOLUTION;detector.analyzePose=false;String line;
            while((line=reader.readLine())!=null){String[] p=line.split("\t");double t=offset+Double.parseDouble(p[0]);Bitmap image;
                try(var input=assets.open(name+"/"+p[1])){image=BitmapFactory.decodeStream(input);}
                assertNotNull(image);
                try{detector.resolution=fixedInput>0?fixedInput:LiveResolution.choose(detector.resolution,engine.recentHoop(t),engine.debug.above!=null);var result=detector.detect(image,t);engine.update(result.detections(),null,t,image.getWidth(),image.getHeight());trace.println(t+"\t"+engine.shots.size()+"\t"+engine.made+"\t"+engine.arcReason+"\t"+engine.debug.state+"\t"+engine.debug.reason+"\t"+engine.debug.ball+"\t"+engine.debug.hoop+"\t"+result.detections());}
                finally{image.recycle();}
            }
        }
        assertEquals(name,beforeShots+attempts,engine.shots.size());assertEquals(name,beforeMade+2,engine.made);
        for(int i=beforeShots;i<beforeShots+attempts-2;i++)assertNotEquals("確認進球",engine.shots.get(i).outcome);
        for(int i=beforeShots+attempts-2;i<beforeShots+attempts;i++)assertEquals("確認進球",engine.shots.get(i).outcome);
    }
    @Test public void fiveShotTwoMadeReferenceOnActualAndroidModel()throws Exception{verify("reference-00",5);}
    @Test public void fourShotTwoMadeReferenceOnActualAndroidModel()throws Exception{verify("reference-01",4);}
    @Test public void distantFourShotTwoMadeReferenceOnActualAndroidModel()throws Exception{verify("reference-06",4);}
    @Test public void consecutiveClipsKeepNineShotsFourMadeWithoutReset()throws Exception{
        AnalysisEngine engine=new AnalysisEngine();verify("reference-00",5,engine,0);verify("reference-01",4,engine,16.7666667);assertEquals(9,engine.shots.size());assertEquals(4,engine.made);
    }
    @Test public void fasterFullFrameKeepsNineShotsFourMadeWithoutReset()throws Exception{
        AnalysisEngine engine=new AnalysisEngine();verify("reference-00",5,engine,0,416);verify("reference-01",4,engine,16.7666667,416);assertEquals(9,engine.shots.size());assertEquals(4,engine.made);
    }
}
