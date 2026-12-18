package com.swishai.mobile;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.File;
import java.util.List;
import static org.junit.Assert.*;

public class TrainingVideoTest {
    @Test public void annotatedRecordingSurvivesPauseAndSourceRotation()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();File f=new File(c.getCacheDir(),"training-video-test.mp4");
        Bitmap landscape=Bitmap.createBitmap(640,480,Bitmap.Config.ARGB_8888),portrait=Bitmap.createBitmap(480,640,Bitmap.Config.ARGB_8888);landscape.eraseColor(Color.rgb(30,90,60));portrait.eraseColor(Color.rgb(30,90,60));
        try{
            AnalysisRecorder recorder=new AnalysisRecorder(f);
            OverlayView.Frame frame=new OverlayView.Frame(640,480,List.of(new AnalysisEngine.Detection(0,.9f,200,100,220,120)),List.of(new AnalysisEngine.Point(0,180,150),new AnalysisEngine.Point(.1,210,110)),List.of(),"",10,6,"正常",10,8,null,"");
            for(int i=0;i<16;i++){recorder.offer(i<8?landscape:portrait,i<8?frame:null,i>=8,false,"測試球員","目標進球 5 球\n已達標 · 加練中",10,6);Thread.sleep(160);}
            recorder.close();assertTrue(f.length()>1000);
            try(MediaMetadataRetriever reader=new MediaMetadataRetriever()){
                reader.setDataSource(f.getAbsolutePath());assertEquals("540",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));assertEquals("720",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));assertTrue(Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))>=2000);
                Bitmap first=reader.getFrameAtTime(100000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(first);assertTrue(first.getHeight()>first.getWidth());first.recycle();
                Bitmap last=reader.getFrameAtTime(2000000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(last);last.recycle();
            }
        }finally{landscape.recycle();portrait.recycle();f.delete();}
    }
}
