package com.swishai.mobile;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import static org.junit.Assert.*;

/** Research test: process source timestamps sequentially rather than dropping frames for live speed. */
@RunWith(AndroidJUnit4.class)
public class OfflineReferenceTest {
    @Test public void analyzeEveryTimestamp() throws Exception {
        var inst=InstrumentationRegistry.getInstrumentation();
        var context=inst.getTargetContext();
        var args=InstrumentationRegistry.getArguments();
        int fps=Integer.parseInt(args.getString("source_fps","30"));
        assertTrue(fps>0&&fps<=60);
        File source=new File(context.getFilesDir(),"offline-reference-input.mp4");
        assertTrue("Reference video not staged",source.isFile());
        AnalysisEngine engine=new AnalysisEngine();
        long start=android.os.SystemClock.elapsedRealtime(); int frames=0;
        try(MediaMetadataRetriever reader=new MediaMetadataRetriever(); Detector detector=new Detector(context,"NCNN_FP16_CPU");
            PrintWriter trace=new PrintWriter(new File(context.getFilesDir(),"offline-reference-trace.jsonl"),"UTF-8")) {
            detector.analyzePose=false;
            reader.setDataSource(source.getAbsolutePath());
            long duration=Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            long limit=Long.parseLong(args.getString("max_ms","0"));
            if(limit>0)duration=Math.min(duration,limit);
            int width=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            double scale=Math.min(1,1280.0/Math.max(width,height));
            int outWidth=Math.max(2,(int)Math.round(width*scale)),outHeight=Math.max(2,(int)Math.round(height*scale));
            for(long t=0;t<duration*1000;t+=1_000_000L/fps){
                Bitmap frame=Build.VERSION.SDK_INT>=27?reader.getScaledFrameAtTime(t,MediaMetadataRetriever.OPTION_CLOSEST,outWidth,outHeight):reader.getFrameAtTime(t,MediaMetadataRetriever.OPTION_CLOSEST);
                if(frame==null)throw new IllegalStateException("Video decode failed at "+t);
                try{
                    double seconds=t/1_000_000.0;
                    HoopFocus.Region focus=HoopFocus.chooseLive(engine.recentHoop(seconds),engine.trail,seconds,frame.getWidth(),frame.getHeight(),frames);
                    boolean seeking=engine.recentHoop(seconds)==null;
                    Detector.Result result=focus==null?detector.detect(frame,seconds):detector.detectRegion(frame,seconds,focus);
                    engine.update(result.detections(),null,seconds,frame.getWidth(),frame.getHeight(),focus==null||seeking);
                    JSONArray boxes=new JSONArray();
                    for(var d:result.detections())boxes.put(new JSONArray().put(d.cls()).put(d.confidence()).put(d.x1()).put(d.y1()).put(d.x2()).put(d.y2()));
                    trace.println(new JSONObject().put("source_seconds",seconds).put("width",frame.getWidth()).put("height",frame.getHeight())
                        .put("detections",boxes).put("shots",engine.shots.size()).put("made",engine.made).put("focus",focus!=null));
                    if(frames%150==0)trace.flush();
                    frames++;
                }finally{frame.recycle();}
            }
        }
        JSONObject result=new JSONObject().put("frames",frames).put("fps_source",fps).put("max_ms",args.getString("max_ms","0")).put("shots",engine.shots.size()).put("made",engine.made).put("elapsed_ms",android.os.SystemClock.elapsedRealtime()-start);
        Files.write(new File(context.getFilesDir(),"offline-reference-result.json").toPath(),result.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue(frames>0);
    }
}
