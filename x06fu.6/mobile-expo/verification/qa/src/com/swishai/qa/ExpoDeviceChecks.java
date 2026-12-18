package com.swishai.qa;

import android.app.*;
import android.os.Bundle;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;
import org.json.*;

/** Test-only observer/cleanup. Targets only the two fixture names created by this run. */
public final class ExpoDeviceChecks extends Instrumentation {
    private String action;
    private static final String[] NAMES={"ExpoQA1020_A","ExpoQA1020_B"};
    @Override public void onCreate(Bundle args){super.onCreate(args);action=args.getString("action","inspect");start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!action.equals("inspect")&&!action.equals("cleanup"))throw new IllegalArgumentException("Unknown test action");
            Context context=getTargetContext();
            if(!context.getPackageName().equals("com.swishai.island.expo"))throw new IllegalStateException("Wrong target; original app must not be touched");
            File database=context.getDatabasePath("training.db");
            if(!database.isFile())throw new IllegalStateException("Open the Expo app first");
            try(SQLiteDatabase db=SQLiteDatabase.openDatabase(database.getPath(),null,SQLiteDatabase.OPEN_READWRITE)){
                db.setForeignKeyConstraintsEnabled(true);
                if(db.getVersion()!=3)throw new IllegalStateException("Unknown database schema");
                JSONArray players=new JSONArray(),sessions=new JSONArray();List<Long> ids=new ArrayList<>();
                try(Cursor c=db.rawQuery("SELECT id,name FROM players WHERE name IN (?,?) ORDER BY id",NAMES)){
                    while(c.moveToNext()){long id=c.getLong(0);ids.add(id);players.put(new JSONObject().put("id",id).put("name",c.getString(1)));}
                }
                for(long player:ids){
                    try(Cursor c=db.rawQuery("SELECT * FROM sessions WHERE player_id=? ORDER BY id",new String[]{""+player})){
                        while(c.moveToNext()){
                            JSONObject row=new JSONObject();
                            for(int column=0;column<c.getColumnCount();column++){
                                String name=c.getColumnName(column);
                                if(c.isNull(column))row.put(name,JSONObject.NULL);
                                else if(c.getType(column)==Cursor.FIELD_TYPE_INTEGER)row.put(name,c.getLong(column));
                                else row.put(name,c.getString(column));
                            }
                            String filename=row.getString("video");long session=row.getLong("id");
                            if(action.equals("cleanup")&&row.getString("state").equals("active"))throw new IllegalStateException("Finish fixture training before cleanup");
                            if(!filename.isEmpty()){
                                if(!filename.matches("training-[0-9]+\\.mp4"))throw new IllegalStateException("Invalid fixture video path");
                                File file=new File(new File(context.getFilesDir(),"training-videos"),filename);
                                row.put("video_exists",file.isFile()).put("video_bytes",file.length());
                                if(file.isFile()&&action.equals("inspect"))inspectVideo(context,file,session,row);
                            }
                            sessions.put(row);
                        }
                    }
                }
                if(action.equals("cleanup")){
                    db.beginTransaction();try{
                        for(int i=0;i<sessions.length();i++){
                            JSONObject row=sessions.getJSONObject(i);String name=row.getString("video");
                            if(!name.isEmpty()){File f=new File(new File(context.getFilesDir(),"training-videos"),name);if(f.exists()&&!f.delete())throw new IOException("Cannot remove test video");}
                            File frame=new File(context.getCacheDir(),"expo-qa-frame-"+row.getLong("id")+".png");if(frame.exists()&&!frame.delete())throw new IOException("Cannot remove test frame");
                        }
                        for(long id:ids){String[] args={""+id};db.delete("sessions","player_id=?",args);db.delete("expo_goals","player_id=?",args);db.delete("players","id=? AND name IN ('ExpoQA1020_A','ExpoQA1020_B')",args);}
                        db.setTransactionSuccessful();
                    }finally{db.endTransaction();}
                }
                JSONObject report=new JSONObject().put("action",action).put("players",players).put("sessions",sessions);
                result.putString("report",report.toString());
            }
            finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("error",error.toString());finish(Activity.RESULT_CANCELED,result);}
    }
    private void inspectVideo(Context context,File video,long id,JSONObject result)throws Exception{
        MediaMetadataRetriever media=new MediaMetadataRetriever();try{
            media.setDataSource(video.getPath());
            result.put("video_duration_ms",media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            result.put("video_width",media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            result.put("video_height",media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            result.put("video_frame_count",media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
            Bitmap frame=media.getFrameAtTime(0);result.put("video_decodable",frame!=null);
            if(frame!=null){File image=new File(context.getCacheDir(),"expo-qa-frame-"+id+".png");try(FileOutputStream output=new FileOutputStream(image)){frame.compress(Bitmap.CompressFormat.PNG,100,output);}frame.recycle();result.put("frame_file",image.getName());}
        }finally{media.release();}
    }
}
