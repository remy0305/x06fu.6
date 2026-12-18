package com.swishai.mobile;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.widget.Toast;
import java.io.*;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Gallery copies are independent exports; deleting an App record keeps the user's album copy. */
final class TrainingGallery {
    private static final AtomicBoolean syncing=new AtomicBoolean();
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    static boolean permitted(Context c){return Build.VERSION.SDK_INT>=29||c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;}
    private static String key(TrainingStats.Result r){return r.id()+"-"+r.startedAt();}
    static String name(TrainingStats.Result r){return "投籃訓練_"+DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").format(Instant.ofEpochMilli(r.startedAt()).atZone(ZoneId.systemDefault()))+"_"+r.id()+".mp4";}
    static synchronized Uri save(Context c,TrainingStore store,TrainingStats.Result r)throws IOException {
        if(r.state().equals("active")||r.deletedAt()>0)throw new IOException("訓練尚未完成或已在垃圾桶");
        var prefs=c.getSharedPreferences("gallery-videos",Context.MODE_PRIVATE);
        String saved=prefs.getString(key(r),null);
        // Do not recreate a copy the user has deliberately removed from their gallery.
        if(saved!=null)return Uri.parse(saved);
        if(!permitted(c))throw new IOException("請允許儲存影片到相簿");
        File source=store.videoFile(r.video());
        if(source==null||!source.isFile()||source.length()==0)throw new IOException("沒有可存到相簿的影片");
        try(var reader=new MediaMetadataRetriever()){
            reader.setDataSource(source.getAbsolutePath());
            if(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)==null)throw new IOException("影片尚未完整完成");
        }catch(RuntimeException e){throw new IOException("影片無法解碼，原檔已保留",e);}
        var resolver=c.getContentResolver();ContentValues values=new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME,name(r));values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");
        values.put(MediaStore.Video.Media.DATE_TAKEN,r.startedAt());
        if(Build.VERSION.SDK_INT>=29){values.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/投籃訓練/");values.put(MediaStore.Video.Media.IS_PENDING,1);}
        else{
            File dir=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),"投籃訓練");
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("無法建立相簿資料夾");
            values.put(MediaStore.Video.Media.DATA,new File(dir,name(r)).getAbsolutePath());
        }
        Uri uri=resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("相簿無法建立影片");
        try {
            try(OutputStream out=resolver.openOutputStream(uri,"w")){
                if(out==null)throw new IOException("相簿無法寫入影片");Files.copy(source.toPath(),out);
            }
            if(Build.VERSION.SDK_INT>=29){values.clear();values.put(MediaStore.Video.Media.IS_PENDING,0);if(resolver.update(uri,values,null,null)!=1)throw new IOException("相簿影片尚未發布");}
            if(!prefs.edit().putString(key(r),uri.toString()).commit())throw new IOException("無法記住相簿儲存結果");
            return uri;
        }catch(IOException|RuntimeException e){resolver.delete(uri,null,null);throw e;}
    }
    static void sync(Context source){
        Context c=source.getApplicationContext();if(!permitted(c)||!syncing.compareAndSet(false,true))return;
        worker.execute(()->{
            int count=0,failed=0;
            try(var store=new TrainingStore(c)){
                for(var p:store.players())for(var r:store.results(p.id())){
                    if(r.state().equals("active")||r.video().isEmpty()||c.getSharedPreferences("gallery-videos",0).contains(key(r)))continue;
                    try{save(c,store,r);count++;}catch(IOException|RuntimeException e){failed++;new AppLog(c).write("Gallery export failed session="+r.id(),e);}
                }
            }catch(RuntimeException e){failed++;new AppLog(c).write("Gallery sync failed",e);}
            finally{syncing.set(false);}
            String message=failed>0?"有 "+failed+" 段影片未存入相簿，App 原檔保留；可按「補存影片到手機相簿」重試。":count>0?"已存 "+count+" 段影片至相簿「投籃訓練」。":"";
            if(!message.isEmpty())new Handler(Looper.getMainLooper()).post(()->Toast.makeText(c,message,Toast.LENGTH_LONG).show());
        });
    }
}
