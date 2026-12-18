package com.swishai.mobile;

import android.os.SystemClock;
import android.content.Intent;
import android.widget.Button;
import androidx.camera.view.PreviewView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

/** Runs the normal camera pipeline while an external screen plays a reference clip. */
@RunWith(AndroidJUnit4.class)
public class OpticalReferenceTest {
    @Test public void captureReference() throws Exception {
        var inst=InstrumentationRegistry.getInstrumentation();
        var args=InstrumentationRegistry.getArguments();
        long duration=Long.parseLong(args.getString("duration_ms","12000"));
        File dir=inst.getTargetContext().getFilesDir();
        File ready=new File(dir,"optical-reference-ready.json"), ack=new File(dir,"optical-reference-ack.json"), result=new File(dir,"optical-reference-result.json");
        long playerId;
        try(TrainingStore store=new TrainingStore(inst.getTargetContext(),"optical-reference-test.db")){
            var players=store.players();
            playerId=players.isEmpty()?store.addPlayer("相機測試").id():players.get(0).id();
        }
        Intent intent=new Intent(inst.getTargetContext(),MainActivity.class).putExtra("reference_test",true).putExtra("player_id",playerId).putExtra("auto_start",false);
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(intent)) {
            long deadline=SystemClock.elapsedRealtime()+60000; boolean[] available={false};
            while(SystemClock.elapsedRealtime()<deadline&&!available[0]) {
                scenario.onActivity(a->available[0]=a.<Button>findViewById(R.id.start_analysis).isEnabled()&&a.<PreviewView>findViewById(R.id.camera_preview).getPreviewStreamState().getValue()==PreviewView.StreamState.STREAMING);
                if(!available[0])Thread.sleep(200);
            }
            assertTrue("Camera unavailable",available[0]);
            scenario.onActivity(a->{
                android.graphics.Bitmap image=a.<PreviewView>findViewById(R.id.camera_preview).getBitmap();
                if(image!=null)try(java.io.FileOutputStream out=new java.io.FileOutputStream(new File(dir,"optical-reference-preview.jpg"))){image.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,out);}catch(java.io.IOException e){throw new RuntimeException(e);}finally{image.recycle();}
            });
            scenario.onActivity(a->a.findViewById(R.id.start_analysis).performClick());
            Thread.sleep(2000);
            Files.write(ready.toPath(),new JSONObject().put("ready",true).toString().getBytes(StandardCharsets.UTF_8));
            deadline=SystemClock.elapsedRealtime()+60000;
            while(!ack.exists()&&SystemClock.elapsedRealtime()<deadline)Thread.sleep(100);
            assertTrue("Player did not start",ack.exists());
            Thread.sleep(duration+2000);
            scenario.onActivity(a->{try {
                var frame=a.<OverlayView>findViewById(R.id.camera_overlay).frame;
                assertNotNull("No analyzed frame",frame);
                var m=a.liveMetrics.sample();
                JSONObject row=new JSONObject().put("shots",frame.shots()).put("made",frame.made()).put("analysis_fps",m.analysisFps()).put("processing_ms",m.meanProcessingMs());
                Files.write(result.toPath(),row.toString().getBytes(StandardCharsets.UTF_8));
            }catch(Exception e){throw new RuntimeException(e);}});
        }
    }
}
