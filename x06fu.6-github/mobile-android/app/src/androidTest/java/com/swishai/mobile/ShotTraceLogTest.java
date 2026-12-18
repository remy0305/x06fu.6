package com.swishai.mobile;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.core.app.ApplicationProvider;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ShotTraceLogTest {
    @Test public void persistsFrameEvidenceAfterLoggerCloses()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        File file=new File(context.getFilesDir(),"shot-trace.jsonl");
        long previous=file.exists()?file.length():0;
        AnalysisEngine engine=new AnalysisEngine();engine.arcReason="日誌驗證：球軌跡不足";
        engine.trail.add(new AnalysisEngine.Point(1,120,90));
        ShotTraceLog logger=new ShotTraceLog(context);
        logger.frame(engine,List.of(new AnalysisEngine.Detection(0,.9f,100,80,140,100)),1,77,88,480,640,10,30,90);
        logger.close();
        for(int i=0;i<100&&(!file.exists()||file.length()<=previous);i++)Thread.sleep(20);
        assertTrue(file.exists());
        List<String> lines=Files.readAllLines(file.toPath());
        JSONObject row=new JSONObject(lines.get(lines.size()-1));
        assertEquals(77,row.getInt("analysis_token"));
        assertEquals(engine.arcReason,row.getString("arc_reason"));
        assertEquals(1,row.getJSONArray("trajectory").length());
        assertEquals(1,row.getJSONArray("detections").length());
        assertEquals(0,row.getInt("log_dropped_frames"));
    }
}
