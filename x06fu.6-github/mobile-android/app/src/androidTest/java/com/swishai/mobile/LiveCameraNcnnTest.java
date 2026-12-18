package com.swishai.mobile;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.widget.*;
import androidx.camera.view.PreviewView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Optical tests need the rear camera physically aimed at the desktop test player. */
@RunWith(AndroidJUnit4.class)
public class LiveCameraNcnnTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private void ready(ActivityScenario<MainActivity> scenario)throws Exception{
        AtomicBoolean value=new AtomicBoolean();long deadline=SystemClock.elapsedRealtime()+60_000;
        while(SystemClock.elapsedRealtime()<deadline){scenario.onActivity(a->value.set(a.<Button>findViewById(R.id.start_analysis).isEnabled()&&a.<PreviewView>findViewById(R.id.camera_preview).getPreviewStreamState().getValue()==PreviewView.StreamState.STREAMING));if(value.get())return;Thread.sleep(200);}
        scenario.onActivity(a->fail(a.<TextView>findViewById(R.id.analysis_status).getText().toString()));
    }
    private void configure(ActivityScenario<MainActivity> scenario)throws Exception{
        ready(scenario);
        scenario.onActivity(a->{a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);a.<CheckBox>findViewById(R.id.show_skeleton).setChecked(false);a.<CheckBox>findViewById(R.id.show_angles).setChecked(false);
            if(!a.<Button>findViewById(R.id.inference_backend).getText().toString().contains("NCNN"))a.findViewById(R.id.inference_backend).performClick();});
        Thread.sleep(1200);ready(scenario);
    }
    private void savePreview(ActivityScenario<MainActivity> scenario,String name){scenario.onActivity(a->{
        Bitmap image=a.<PreviewView>findViewById(R.id.camera_preview).getBitmap();assertNotNull("No real camera preview",image);
        try(var file=new FileOutputStream(new File(context.getFilesDir(),name))){assertTrue(image.compress(Bitmap.CompressFormat.JPEG,92,file));}
        catch(IOException error){throw new RuntimeException(error);}finally{image.recycle();}
    });}
    private JSONObject result(MainActivity a,String mode,int trial)throws JSONException{
        var m=a.liveMetrics.sample();var frame=a.<OverlayView>findViewById(R.id.camera_overlay).frame;assertNotNull("No published camera analysis",frame);
        // Statistics are read from the exact published immutable UI result.
        String stats=a.<TextView>findViewById(R.id.statistics).getText().toString();
        return new JSONObject().put("mode",mode).put("trial",trial).put("wall_ms",System.currentTimeMillis()).put("backend","NCNN_FP16_CPU").put("input_size",416).put("skeleton",false).put("angles",false)
            .put("captured",m.captured()).put("completed",m.completed()).put("drawn",m.drawn()).put("camera_callback_fps",m.captureFps()).put("analysis_fps",m.analysisFps()).put("overlay_draw_fps",m.overlayDrawFps())
            .put("processing_ms",m.meanProcessingMs()).put("callback_to_completion_ms",m.meanCaptureToCompleteMs()).put("callback_to_draw_ms",m.meanCaptureToDrawMs()).put("statistics",stats)
            .put("shots",frame.shots()).put("made",frame.made()).put("expected_shots",mode.startsWith("optical")?5:JSONObject.NULL).put("expected_made",mode.startsWith("optical")?2:JSONObject.NULL)
            .put("status",a.<TextView>findViewById(R.id.analysis_status).getText().toString()).put("kept_running",a.<Button>findViewById(R.id.start_analysis).getText().toString().equals("停止分析"));
    }
    private void append(JSONObject row)throws IOException{try(var out=new FileOutputStream(new File(context.getFilesDir(),"camera-ncnn-results.jsonl"),true)){out.write((row+"\n").getBytes(StandardCharsets.UTF_8));}android.util.Log.i("SwishAI-CameraTest",row.toString());}
    @Test public void measureActualCameraPipeline()throws Exception{
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            configure(scenario);savePreview(scenario,"camera-ncnn-preview.jpg");
            scenario.onActivity(a->a.findViewById(R.id.start_analysis).performClick());Thread.sleep(5000);
            scenario.onActivity(a->a.liveMetrics.reset());Thread.sleep(20_000);
            scenario.onActivity(a->{try{JSONObject row=result(a,"actual_camera_fps",0);assertTrue(row.toString(),row.getDouble("analysis_fps")>0);assertTrue(row.toString(),row.getDouble("overlay_draw_fps")>0);assertTrue(row.getBoolean("kept_running"));append(row);}catch(Exception error){throw new RuntimeException(error);}});
        }
    }
    @Test public void switchBackendsOnlyWhenStoppedAndKeepCameraPreview()throws Exception{
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            configure(scenario);
            scenario.onActivity(a->{a.findViewById(R.id.start_analysis).performClick();assertFalse(a.findViewById(R.id.inference_backend).isEnabled());a.findViewById(R.id.start_analysis).performClick();a.findViewById(R.id.inference_backend).performClick();});
            ready(scenario);
            scenario.onActivity(a->{assertTrue(a.<Button>findViewById(R.id.inference_backend).getText().toString().contains("ONNX"));a.findViewById(R.id.start_analysis).performClick();});Thread.sleep(2500);
            scenario.onActivity(a->{assertTrue(a.<TextView>findViewById(R.id.analysis_status).getText().toString().contains("ONNX CPU"));a.findViewById(R.id.start_analysis).performClick();assertEquals(PreviewView.StreamState.STREAMING,a.<PreviewView>findViewById(R.id.camera_preview).getPreviewStreamState().getValue());a.findViewById(R.id.inference_backend).performClick();});
            ready(scenario);scenario.onActivity(a->a.findViewById(R.id.start_analysis).performClick());Thread.sleep(2500);
            scenario.onActivity(a->{assertTrue(a.<TextView>findViewById(R.id.analysis_status).getText().toString().contains("NCNN FP16 CPU · 416"));assertFalse(a.isFinishing());});
        }
    }
    @Test public void threePhysicalCameraTrialsOfFiveShotsTwoMade()throws Exception{
        int trials=Integer.parseInt(InstrumentationRegistry.getArguments().getString("optical_trials","3"));
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            configure(scenario);savePreview(scenario,"camera-optical-preview.jpg");
            for(int trial=1;trial<=trials;trial++){
                final int number=trial;
                scenario.onActivity(a->{a.findViewById(R.id.reset_statistics).performClick();a.findViewById(R.id.start_analysis).performClick();});
                Thread.sleep(1500);scenario.onActivity(a->a.liveMetrics.reset());
                JSONObject command=new JSONObject().put("trial",trial).put("phase","ready").put("wall_ms",System.currentTimeMillis());
                try(var out=new FileOutputStream(new File(context.getFilesDir(),"camera-player-ready.json"))){out.write(command.toString().getBytes(StandardCharsets.UTF_8));}
                File ack=new File(context.getFilesDir(),"camera-player-ack.json");long deadline=SystemClock.elapsedRealtime()+30_000;boolean acknowledged=false;
                while(SystemClock.elapsedRealtime()<deadline){if(ack.exists()){try{JSONObject data=new JSONObject(new String(java.nio.file.Files.readAllBytes(ack.toPath()),StandardCharsets.UTF_8));if(data.optInt("trial")==trial){acknowledged=true;break;}}catch(JSONException ignored){}}Thread.sleep(100);}
                assertTrue("Desktop player did not acknowledge trial "+trial,acknowledged);
                Thread.sleep(20_000);
                scenario.onActivity(a->{try{append(result(a,"optical_screen_five_shots_two_made",number));assertEquals("停止分析",a.<Button>findViewById(R.id.start_analysis).getText().toString());a.findViewById(R.id.start_analysis).performClick();}catch(Exception error){throw new RuntimeException(error);}});
            }
        }
    }
}
