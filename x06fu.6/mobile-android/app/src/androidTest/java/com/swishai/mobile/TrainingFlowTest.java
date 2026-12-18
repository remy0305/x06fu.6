package com.swishai.mobile;

import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.view.*;
import android.widget.*;
import androidx.camera.view.PreviewView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.io.*;
import java.time.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Only test-owned players and records are removed; existing phone data is preserved. */
public class TrainingFlowTest {
    private Context context;private long player;private String name;
    @Before public void prepare(){context=InstrumentationRegistry.getInstrumentation().getTargetContext();try(TrainingStore store=new TrainingStore(context)){name="海島測試 "+System.nanoTime();player=store.addPlayer(name).id();}}
    @After public void cleanup()throws Exception{Thread.sleep(1500);try(TrainingStore store=new TrainingStore(context)){for(var r:store.results(player)){var prefs=context.getSharedPreferences("gallery-videos",0);String key=r.id()+"-"+r.startedAt(),uri=prefs.getString(key,null);if(uri!=null){context.getContentResolver().delete(android.net.Uri.parse(uri),null,null);prefs.edit().remove(key).commit();}File f=store.videoFile(r.video());if(f!=null)f.delete();}store.getWritableDatabase().delete("sessions","player_id=?",new String[]{""+player});store.getWritableDatabase().delete("players","id=?",new String[]{""+player});}}
    private void screenshot(String name)throws Exception{Bitmap b=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();assertNotNull(b);try(FileOutputStream file=new FileOutputStream(new File(context.getFilesDir(),name))){b.compress(Bitmap.CompressFormat.PNG,100,file);}b.recycle();}
    private Button find(View v,String value){if(v instanceof Button b&&b.getText().toString().contains(value))return b;if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){Button result=find(g.getChildAt(i),value);if(result!=null)return result;}return null;}
    private android.view.accessibility.AccessibilityNodeInfo node(android.view.accessibility.AccessibilityNodeInfo root,String value,boolean label){
        if(root==null)return null;CharSequence text=label?root.getContentDescription():root.getText();if(text!=null&&text.toString().equals(value))return root;
        for(int j=0;j<root.getChildCount();j++){var match=node(root.getChild(j),value,label);if(match!=null)return match;}return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo scrollable(android.view.accessibility.AccessibilityNodeInfo root){if(root==null)return null;if(root.isScrollable())return root;for(int j=0;j<root.getChildCount();j++){var s=scrollable(root.getChild(j));if(s!=null)return s;}return null;}
    private android.view.accessibility.AccessibilityNodeInfo locate(String text,boolean label)throws Exception{
        for(int tries=0;tries<5;tries++){var root=InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();var item=node(root,text,label);if(item!=null){item.performAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());Thread.sleep(100);return item;}var s=scrollable(root);if(s==null)break;s.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);Thread.sleep(200);}return null;
    }
    private void clickText(String text)throws Exception{var item=locate(text,false);assertNotNull(text,item);assertTrue(item.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));Thread.sleep(300);}
    private void setField(String label,String value)throws Exception{var item=locate(label,true);assertNotNull(label,item);android.os.Bundle args=new android.os.Bundle();args.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);assertTrue(item.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,args));Thread.sleep(100);}
    @Test public void removedCourtExtraCannotBlockAutomaticTraining()throws Exception{
        Intent intent=new Intent(context,MainActivity.class).putExtra("player_id",player).putExtra("track_court",true);
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(intent)){
            AtomicBoolean ready=new AtomicBoolean();long deadline=System.currentTimeMillis()+45000;
            while(System.currentTimeMillis()<deadline){scene.onActivity(a->ready.set(a.<Button>findViewById(R.id.start_analysis).getText().toString().equals("暫停訓練")));if(ready.get())break;Thread.sleep(200);}assertTrue("Training starts without calibration even with the old extra",ready.get());
            scene.onActivity(a->{assertNull(a.findViewById(R.id.court_calibration));assertNull(a.findViewById(R.id.court_map));assertNull(a.findViewById(R.id.court_readout));});
            scene.moveToState(Lifecycle.State.CREATED);Thread.sleep(2000);
        }
    }
    @Test public void historyEditTrashAndRestoreThroughVisibleControls()throws Exception{
        long id;try(TrainingStore store=new TrainingStore(context)){id=store.start(player,System.currentTimeMillis(),ZoneId.systemDefault(),new TrainingGoal(20,0,0,true));store.update(id,20,8,System.currentTimeMillis());store.finish(id,true,System.currentTimeMillis());}
        Intent intent=new Intent(context,TrainingHistoryActivity.class).putExtra("player_id",player).putExtra("result_id",id);
        try(ActivityScenario<TrainingHistoryActivity> scene=ActivityScenario.launch(intent)){
            Thread.sleep(400);screenshot("island-result.png");clickText("編輯紀錄");setField("訓練名稱","定點投籃");setField("實際出手次數","22");setField("實際進球數","12");setField("備註","核對影片後修正");screenshot("island-edit.png");clickText("儲存修改");
            try(TrainingStore store=new TrainingStore(context)){assertEquals(22,store.get(id).shots());assertEquals(12,store.get(id).made());assertEquals("定點投籃",store.get(id).title());}
            clickText("移到垃圾桶");clickText("移到垃圾桶");try(TrainingStore store=new TrainingStore(context)){assertTrue(store.results(player).isEmpty());assertTrue(store.get(id).deletedAt()>0);}
            clickText("垃圾桶 · 保留 30 天");screenshot("island-trash.png");clickText("還原紀錄與影片");try(TrainingStore store=new TrainingStore(context)){assertEquals(0,store.get(id).deletedAt());assertEquals(1,store.results(player).size());}
        }
    }
    @Test public void deleteAndRestorePlayerThroughVisibleControls()throws Exception{
        long id;try(var store=new TrainingStore(context)){id=store.start(player,System.currentTimeMillis(),ZoneId.systemDefault());store.update(id,10,6,System.currentTimeMillis());store.finish(id,true,System.currentTimeMillis());}
        try(ActivityScenario<IslandHomeActivity> scene=ActivityScenario.launch(IslandHomeActivity.class)){
            Thread.sleep(500);scene.onActivity(a->{var button=find(a.getWindow().getDecorView(),name);assertNotNull(button);button.performClick();});
            clickText("刪除球員");clickText("刪除球員");try(var store=new TrainingStore(context)){assertTrue(store.players().stream().noneMatch(p->p.id()==player));assertTrue(store.get(id).deletedAt()>0);}
            clickText("垃圾桶 · 保留 30 天");screenshot("player-trash.png");clickText("還原球員與一併刪除的紀錄");
            try(var store=new TrainingStore(context)){assertTrue(store.players().stream().anyMatch(p->p.id()==player));assertEquals(0,store.get(id).deletedAt());assertEquals(6,store.get(id).made());}
        }
    }
    @Test public void portraitRosterPlayerAndHistoryScreens()throws Exception{
        try(TrainingStore store=new TrainingStore(context)){
            long yesterday=LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),today=System.currentTimeMillis();
            for(long time:new long[]{yesterday,today-3600000,today}){long id=store.start(player,time,ZoneId.systemDefault(),new TrainingGoal(20,0,0,true));store.update(id,20,time==yesterday?8:time==today?14:12,time+60000);store.finish(id,true,time+60000);}
        }
        try(ActivityScenario<IslandHomeActivity> scene=ActivityScenario.launch(IslandHomeActivity.class)){
            Thread.sleep(500);screenshot("island-roster.png");scene.onActivity(a->{Button b=find(a.getWindow().getDecorView(),name);assertNotNull(b);b.performClick();});Thread.sleep(300);screenshot("island-player.png");
            scene.onActivity(a->{Button b=find(a.getWindow().getDecorView(),"設定訓練目標");assertNotNull(b);b.performClick();});Thread.sleep(300);screenshot("island-goals.png");
        }
        Intent i=new Intent(context,TrainingHistoryActivity.class).putExtra("player_id",player);
        try(ActivityScenario<TrainingHistoryActivity> scene=ActivityScenario.launch(i)){Thread.sleep(500);screenshot("island-history.png");scene.onActivity(a->{Button b=find(a.getWindow().getDecorView(),"比較不同輪");assertNotNull(b);b.performClick();});Thread.sleep(300);screenshot("island-comparison.png");}
    }
    @Test public void timedGoalContinuesPauseRecordsRotationAndBackgroundSaves()throws Exception{
        Intent i=new Intent(context,MainActivity.class).putExtra("player_id",player).putExtra("goal_seconds",1);
        long id;
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(i)){
            AtomicBoolean ready=new AtomicBoolean();long deadline=System.currentTimeMillis()+45000;
            while(System.currentTimeMillis()<deadline){scene.onActivity(a->ready.set(a.<Button>findViewById(R.id.start_analysis).getText().toString().equals("暫停訓練")&&a.<PreviewView>findViewById(R.id.camera_preview).getPreviewStreamState().getValue()==PreviewView.StreamState.STREAMING));if(ready.get())break;Thread.sleep(200);}assertTrue("Camera and model must start",ready.get());
            Thread.sleep(2500);scene.onActivity(a->{View end=a.findViewById(R.id.save_training);android.graphics.Rect visible=new android.graphics.Rect();assertTrue("End-and-save is visible without scrolling",end.getGlobalVisibleRect(visible)&&visible.height()>=.9*end.getHeight());});screenshot("island-training-portrait.png");
            try(TrainingStore store=new TrainingStore(context)){id=store.results(player).get(0).id();assertTrue(store.get(id).reachedMs()>=1000);}
            scene.onActivity(a->a.findViewById(R.id.start_analysis).performClick());Thread.sleep(700);long paused;
            try(TrainingStore store=new TrainingStore(context)){paused=store.get(id).durationMs();}
            Thread.sleep(2000);try(TrainingStore store=new TrainingStore(context)){assertEquals(paused,store.get(id).durationMs());}
            screenshot("island-training-paused.png");scene.onActivity(a->{a.findViewById(R.id.start_analysis).performClick();a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);});Thread.sleep(2500);screenshot("island-training-landscape.png");
            scene.onActivity(a->assertEquals("暫停訓練",a.<Button>findViewById(R.id.start_analysis).getText().toString()));scene.moveToState(Lifecycle.State.CREATED);
            TrainingStats.Result result=null;deadline=System.currentTimeMillis()+15000;
            while(System.currentTimeMillis()<deadline){try(TrainingStore store=new TrainingStore(context)){result=store.get(id);if(result.state().equals("saved"))break;}Thread.sleep(200);}
            assertNotNull(result);assertEquals("saved",result.state());assertTrue(result.durationMs()>1000);
            try(TrainingStore store=new TrainingStore(context);MediaMetadataRetriever video=new MediaMetadataRetriever()){
                File file=store.videoFile(result.video());assertNotNull(file);assertTrue(file.length()>1000);video.setDataSource(file.getAbsolutePath());long length=Long.parseLong(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));assertTrue("Video includes rest while training clock excludes it",length>result.durationMs()+1000);
                java.nio.file.Files.copy(file.toPath(),new File(context.getFilesDir(),"island-training-verification.mp4").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
