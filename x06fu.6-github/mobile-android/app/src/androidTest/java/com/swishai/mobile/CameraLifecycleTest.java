package com.swishai.mobile;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.view.View;
import android.widget.*;
import androidx.camera.view.PreviewView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import android.content.Intent;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Requires CAMERA already granted (adb shell pm grant). Not a substitute for A54 testing. */
@RunWith(AndroidJUnit4.class)
public class CameraLifecycleTest {
    private long testPlayer;
    @Before public void preparePlayer(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();try(TrainingStore store=new TrainingStore(c)){testPlayer=store.addPlayer("相機測試 "+System.nanoTime()).id();}}
    @After public void removeOnlyTestData()throws Exception{Thread.sleep(1500);Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();try(TrainingStore store=new TrainingStore(c)){for(var r:store.results(testPlayer)){var prefs=c.getSharedPreferences("gallery-videos",0);String key=r.id()+"-"+r.startedAt(),uri=prefs.getString(key,null);if(uri!=null){c.getContentResolver().delete(android.net.Uri.parse(uri),null,null);prefs.edit().remove(key).commit();}var f=store.videoFile(r.video());if(f!=null)f.delete();}store.getWritableDatabase().delete("sessions","player_id=?",new String[]{""+testPlayer});store.getWritableDatabase().delete("players","id=?",new String[]{""+testPlayer});}}
    private ActivityScenario<MainActivity> launchTraining(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();return ActivityScenario.launch(new Intent(c,MainActivity.class).putExtra("player_id",testPlayer).putExtra("auto_start",false));}
    @Test public void disabledPoseSwitchesStayDisabledAfterRecreation()throws Exception{
        try(ActivityScenario<MainActivity> scenario=launchTraining()){
            waitReady(scenario);scenario.onActivity(a->{a.<CheckBox>findViewById(R.id.show_skeleton).setChecked(false);a.<CheckBox>findViewById(R.id.show_angles).setChecked(false);});
            for(int i=0;i<4;i++){scenario.recreate();waitReady(scenario);scenario.onActivity(a->{assertFalse(a.<CheckBox>findViewById(R.id.show_skeleton).isChecked());assertFalse(a.<CheckBox>findViewById(R.id.show_angles).isChecked());assertEquals(View.GONE,a.findViewById(R.id.angle_readout).getVisibility());assertFalse(a.isFinishing());});}
        }
    }
    @Test public void measureLiveBallRateWithPoseOnAndOff()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();StringBuilder samples=new StringBuilder();
        try(ActivityScenario<MainActivity> scenario=launchTraining()){
            waitReady(scenario);scenario.onActivity(a->{a.findViewById(R.id.advanced_settings).performClick();a.findViewById(R.id.start_analysis).performClick();});
            for(boolean enabled:new boolean[]{true,false}){
                scenario.onActivity(a->{a.<CheckBox>findViewById(R.id.show_skeleton).setChecked(enabled);a.<CheckBox>findViewById(R.id.show_angles).setChecked(enabled);});
                Thread.sleep(2000);
                for(int i=0;i<8;i++){
                    Thread.sleep(750);scenario.onActivity(a->{String value=a.<TextView>findViewById(R.id.analysis_status).getText().toString();assertTrue(value,value.contains("球追蹤"));assertFalse(value,value.contains("失敗"));assertEquals("暫停訓練",a.<Button>findViewById(R.id.start_analysis).getText().toString());samples.append("pose=").append(enabled).append(' ').append(value.replace('\n',' ')).append('\n');});
                }
            }
        }
        try(java.io.FileWriter file=new java.io.FileWriter(new java.io.File(context.getFilesDir(),"live-rate-samples.txt"))){file.write(samples.toString());}
    }
    @Test public void landscapeAndPortraitKeepAnalysisRequested()throws Exception{
        try(ActivityScenario<MainActivity> scenario=launchTraining()){
            waitReady(scenario);
            scenario.onActivity(a->a.findViewById(R.id.start_analysis).performClick());
            for(int orientation:new int[]{ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}){
                scenario.onActivity(a->a.setRequestedOrientation(orientation));
                AtomicBoolean rotated=new AtomicBoolean();long deadline=System.currentTimeMillis()+15_000;
                int expected=orientation==ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE?Configuration.ORIENTATION_LANDSCAPE:Configuration.ORIENTATION_PORTRAIT;
                while(System.currentTimeMillis()<deadline){scenario.onActivity(a->rotated.set(a.getResources().getConfiguration().orientation==expected));if(rotated.get())break;Thread.sleep(100);}
                assertTrue("Orientation change timed out",rotated.get());waitReady(scenario);
                scenario.onActivity(a->{assertEquals("暫停訓練",a.<Button>findViewById(R.id.start_analysis).getText().toString());assertTrue(a.findViewById(R.id.camera_preview).getWidth()>0);assertTrue(a.findViewById(R.id.camera_preview).getHeight()>0);assertFalse(a.isFinishing());});
            }
        }
    }
    private void waitReady(ActivityScenario<MainActivity> scenario)throws Exception{
        long deadline=System.currentTimeMillis()+60_000;
        AtomicBoolean ready=new AtomicBoolean();
        while(System.currentTimeMillis()<deadline){
            scenario.onActivity(a->ready.set(a.<Button>findViewById(R.id.start_analysis).isEnabled()&&a.<PreviewView>findViewById(R.id.camera_preview).getPreviewStreamState().getValue()==PreviewView.StreamState.STREAMING));
            if(ready.get())return;Thread.sleep(200);
        }
        scenario.onActivity(a->fail("Camera/model not ready: "+a.<TextView>findViewById(R.id.analysis_status).getText()));
    }
    @Test public void startStopRestartsSwitchesResetAndBackground()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("Grant CAMERA before running device tests",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.CAMERA));
        try(ActivityScenario<MainActivity> scenario=launchTraining()){
            waitReady(scenario);
            scenario.onActivity(a->{
                PreviewView preview=a.findViewById(R.id.camera_preview);
                assertEquals(View.VISIBLE,preview.getVisibility());assertTrue(preview.getWidth()>0);
                Button start=a.findViewById(R.id.start_analysis);
                for(int i=0;i<10;i++){
                    start.performClick();assertEquals("暫停訓練",start.getText().toString());
                    assertTrue(preview.getKeepScreenOn());
                    start.performClick();assertEquals("繼續訓練",start.getText().toString());
                    assertFalse(preview.getKeepScreenOn());
                    assertEquals(PreviewView.StreamState.STREAMING,preview.getPreviewStreamState().getValue());
                    assertFalse(a.isFinishing());
                }
                CheckBox skeleton=a.findViewById(R.id.show_skeleton),angles=a.findViewById(R.id.show_angles);
                skeleton.setChecked(false);angles.setChecked(false);assertEquals(View.GONE,a.findViewById(R.id.angle_readout).getVisibility());
                skeleton.setChecked(true);angles.setChecked(true);assertEquals(View.VISIBLE,a.findViewById(R.id.angle_readout).getVisibility());

                start.performClick();assertEquals("暫停訓練",start.getText().toString());
            });
            scenario.moveToState(Lifecycle.State.CREATED);
            Thread.sleep(2500);
            try(TrainingStore store=new TrainingStore(context)){assertTrue(store.results(testPlayer).stream().allMatch(r->!r.state().equals("active")));}
        }
    }
}
