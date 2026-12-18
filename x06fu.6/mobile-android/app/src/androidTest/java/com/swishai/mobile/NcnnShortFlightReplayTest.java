package com.swishai.mobile;
import android.graphics.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
/** Actual A54 NCNN image replay; never described as an optical camera test. */
@RunWith(AndroidJUnit4.class)
public class NcnnShortFlightReplayTest {
    @Test public void threeClipsUseProductionNcnnFocusAndScoring()throws Exception{
        replay("reference-");
    }
    @Test public void twelveFpsClipsUseSameProductionPipeline()throws Exception{
        replay("live-rate-");
    }
    @Test public void nineFpsClipsMatchMeasuredCameraRate()throws Exception{
        replay("live-rate-",9);
    }
    private void replay(String prefix)throws Exception{
        replay(prefix,0);
    }
    private void replay(String prefix,double sampleFps)throws Exception{
        var instrumentation=InstrumentationRegistry.getInstrumentation();var assets=instrumentation.getContext().getAssets();var app=instrumentation.getTargetContext();
        JSONArray report=new JSONArray();
        for(String name:new String[]{prefix+"00",prefix+"06",prefix+"05"}){
            AnalysisEngine engine=new AnalysisEngine();int processed=0,focused=0;long begin=System.nanoTime();double due=0;
            String tag=sampleFps>0?"-9fps":"";
            try(Detector detector=new Detector(app,"NCNN_FP16_CPU");var trace=new FileOutputStream(new File(app.getFilesDir(),name+tag+"-ncnn-replay.jsonl"));var reader=new BufferedReader(new InputStreamReader(assets.open(name+"/frames.tsv"),StandardCharsets.UTF_8))){
                detector.analyzePose=false;String line;
                while((line=reader.readLine())!=null){String[] p=line.split("\t");double t=Double.parseDouble(p[0]);if(sampleFps>0){if(t+.000001<due)continue;due+=1/sampleFps;}Bitmap image;
                    try(var in=assets.open(name+"/"+p[1])){image=BitmapFactory.decodeStream(in);}assertNotNull(image);
                    try{boolean searchingHoop=engine.recentHoop(t)==null;var region=HoopFocus.chooseLive(engine.recentHoop(t),engine.trail,t,image.getWidth(),image.getHeight(),processed);
                        var result=region==null?detector.detect(image,t):detector.detectRegion(image,t,region);
                        engine.update(result.detections(),null,t,image.getWidth(),image.getHeight(),region==null||searchingHoop);processed++;if(region!=null)focused++;
                        JSONArray boxes=new JSONArray();for(var d:result.detections())boxes.put(new JSONArray(new double[]{d.cls(),d.confidence(),d.x1(),d.y1(),d.x2(),d.y2()}));
                        var h=engine.debug.hoop;JSONObject row=new JSONObject().put("time",t).put("detections",boxes).put("focus",region!=null).put("shots",engine.shots.size()).put("made",engine.made).put("state",engine.debug.state).put("reason",engine.debug.reason).put("hoop",h==null?JSONObject.NULL:new JSONArray(new double[]{h.x1(),h.y1(),h.x2(),h.y2()}));
                        trace.write((row+"\n").getBytes(StandardCharsets.UTF_8));
                    }finally{image.recycle();}
                }
            }
            int expectedShots=name.endsWith("00")?5:name.endsWith("06")?4:8,expectedMade=name.endsWith("05")?3:2;
            JSONArray attempts=new JSONArray();for(var shot:engine.shots)attempts.put(new JSONObject().put("id",shot.id).put("time",shot.time).put("source",shot.source).put("outcome",shot.outcome));
            report.put(new JSONObject().put("clip",name).put("shots",engine.shots.size()).put("made",engine.made).put("expected_shots",expectedShots).put("expected_made",expectedMade).put("matches_truth",engine.shots.size()==expectedShots&&engine.made==expectedMade).put("processed",processed).put("focus",focused).put("attempts",attempts).put("replay_throughput_fps",processed/((System.nanoTime()-begin)/1e9)));
            // Preserve completed evidence even when an accuracy assertion fails on a later clip.
            try(var out=new FileOutputStream(new File(app.getFilesDir(),prefix+(sampleFps>0?"9fps-":"")+"ncnn-short-flight-replay.json"))){out.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
            assertTrue("No fabricated extra shots: "+name,engine.shots.size()<=expectedShots);assertTrue("No fabricated extra scores: "+name,engine.made<=expectedMade);
            if(name.endsWith("00")){assertEquals(5,engine.shots.size());assertEquals(2,engine.made);}
            if(prefix.equals("live-rate-")){assertEquals("Shot count at tested live rate: "+name,expectedShots,engine.shots.size());assertEquals("Made count at tested live rate: "+name,expectedMade,engine.made);}
            if(name.endsWith("05")&&engine.shots.size()==8){
                java.util.List<Integer> madeIds=new java.util.ArrayList<>();for(var shot:engine.shots)if(shot.outcome.equals("確認進球"))madeIds.add(shot.id);
                assertEquals("Correct makes, not a false make compensating for a lost make",java.util.List.of(1,4,5),madeIds);
            }
        }
        try(var out=new FileOutputStream(new File(app.getFilesDir(),prefix+(sampleFps>0?"9fps-":"")+"ncnn-short-flight-replay.json"))){out.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
    }
}
