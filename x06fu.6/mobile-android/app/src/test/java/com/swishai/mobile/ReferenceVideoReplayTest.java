package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** Actual model outputs from supplied reference clips, including misses and detector noise. */
public class ReferenceVideoReplayTest {
    private AnalysisEngine replay(int clip,int fps)throws Exception{
        return replay(clip,416,fps);
    }
    private AnalysisEngine replay(int clip,int size,int fps)throws Exception{
        return replayResource("/reference-"+String.format(Locale.US,"%02d",clip)+"-"+size+".tsv",fps);
    }
    private AnalysisEngine replayResource(String resource,int fps)throws Exception{
        AnalysisEngine e=new AnalysisEngine();double next=0;
        try(var input=getClass().getResourceAsStream(resource)){
            assertNotNull(input);
            try(var reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
                String line;while((line=reader.readLine())!=null){String[] p=line.split("\t",-1);double t=Double.parseDouble(p[0]);if(t+.0001<next)continue;next+=1./fps;
                    List<Detection> detections=new ArrayList<>();if(!p[3].isEmpty())for(String box:p[3].split(";")){String[] b=box.split(",");detections.add(new Detection(Integer.parseInt(b[0]),Float.parseFloat(b[1]),Float.parseFloat(b[2]),Float.parseFloat(b[3]),Float.parseFloat(b[4]),Float.parseFloat(b[5])));}
                    e.update(detections,null,t,Integer.parseInt(p[1]),Integer.parseInt(p[2]));
                }
            }
        }
        return e;
    }
    private void verify(int clip,int fps,int attempts)throws Exception{
        AnalysisEngine e=replay(clip,fps);assertEquals(attempts,e.shots.size());assertEquals(2,e.made);
        for(int i=0;i<attempts-2;i++)assertNotEquals("確認進球",e.shots.get(i).outcome);
        for(int i=attempts-2;i<attempts;i++)assertEquals("確認進球",e.shots.get(i).outcome);
    }
    @Test public void fiveShotClipAtTwelveFps()throws Exception{verify(0,12,5);}
    @Test public void fiveShotClipAtSixFps()throws Exception{verify(0,6,5);}
    @Test public void fourShotClipAtTwelveFps()throws Exception{verify(1,12,4);}
    @Test public void fourShotClipAtSixFps()throws Exception{verify(1,6,4);}
    @Test public void distantFourShotClipAtSixFps()throws Exception{AnalysisEngine e=replay(6,512,6);assertEquals(4,e.shots.size());assertEquals(2,e.made);assertNotEquals("確認進球",e.shots.get(0).outcome);assertNotEquals("確認進球",e.shots.get(1).outcome);assertEquals("確認進球",e.shots.get(2).outcome);assertEquals("確認進球",e.shots.get(3).outcome);}
    @Test public void distantFourShotClipAtTwelveFps()throws Exception{AnalysisEngine e=replay(6,512,12);assertEquals(4,e.shots.size());assertEquals(2,e.made);}
    @Test public void actualContinuousPhoneEvidenceRecoversTerminalStateLeak()throws Exception{
        AnalysisEngine e=replayResource("/continuous-phone-1.3.5.tsv",1000);assertEquals(8,e.shots.size());assertEquals(3,e.made);
        assertEquals("確認進球",e.shots.get(3).outcome);assertEquals("確認進球",e.shots.get(6).outcome);assertEquals("確認進球",e.shots.get(7).outcome);
    }
}
