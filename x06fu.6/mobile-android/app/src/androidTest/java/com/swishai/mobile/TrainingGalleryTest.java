package com.swishai.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.time.ZoneId;
import org.junit.*;
import static org.junit.Assert.*;

public class TrainingGalleryTest {
    private Context context;private TrainingStore store;private long id;private Uri exported;
    @Before public void prepare(){context=InstrumentationRegistry.getInstrumentation().getTargetContext();context.deleteDatabase("gallery-instrumentation.db");store=new TrainingStore(context,"gallery-instrumentation.db");long player=store.addPlayer("相簿測試").id();id=store.start(player,System.currentTimeMillis(),ZoneId.systemDefault());}
    @After public void cleanup(){if(exported!=null)context.getContentResolver().delete(exported,null,null);var r=store.get(id);context.getSharedPreferences("gallery-videos",0).edit().remove(r.id()+"-"+r.startedAt()).commit();var file=store.videoFile(r.video());if(file!=null)file.delete();store.close();context.deleteDatabase("gallery-instrumentation.db");}
    @Test public void galleryCopyIsPublishedPlayableIdempotentAndPreservesOriginal()throws Exception{
        var file=store.prepareVideo(id);Bitmap image=Bitmap.createBitmap(160,120,Bitmap.Config.ARGB_8888);image.eraseColor(android.graphics.Color.BLUE);
        try(var encoder=new VideoExporter(file,160,120,8)){for(int i=0;i<8;i++)encoder.write(image,i*125000L);}finally{image.recycle();}
        store.finish(id,true,System.currentTimeMillis());var r=store.get(id);exported=TrainingGallery.save(context,store,r);
        assertEquals(exported,TrainingGallery.save(context,store,r));assertTrue(file.exists());
        try(var in=context.getContentResolver().openInputStream(exported)){assertNotNull(in);assertArrayEquals(Files.readAllBytes(file.toPath()),in.readAllBytes());}
        try(var row=context.getContentResolver().query(exported,new String[]{MediaStore.Video.Media.RELATIVE_PATH,MediaStore.Video.Media.IS_PENDING},null,null,null)){assertNotNull(row);assertTrue(row.moveToFirst());assertEquals("Movies/投籃訓練/",row.getString(0));assertEquals(0,row.getInt(1));}
        try(var reader=new MediaMetadataRetriever()){reader.setDataSource(context,exported);var frame=reader.getFrameAtTime();assertNotNull(frame);frame.recycle();assertTrue(Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))>500);}
        store.trash(id,System.currentTimeMillis());assertTrue(file.exists());try(var in=context.getContentResolver().openInputStream(exported)){assertNotNull(in);}
    }
    @Test public void invalidVideoNeverCreatesGalleryCopyAndKeepsRecord()throws Exception{
        var file=store.prepareVideo(id);Files.write(file.toPath(),new byte[]{1,2,3});store.finish(id,true,System.currentTimeMillis());
        try{TrainingGallery.save(context,store,store.get(id));fail("Invalid clip must not be published");}catch(java.io.IOException expected){assertTrue(file.exists());assertEquals("saved",store.get(id).state());assertFalse(context.getSharedPreferences("gallery-videos",0).contains(id+"-"+store.get(id).startedAt()));}
    }
}
