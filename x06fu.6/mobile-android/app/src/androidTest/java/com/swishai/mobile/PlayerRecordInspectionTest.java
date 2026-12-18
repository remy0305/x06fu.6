package com.swishai.mobile;

import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Read-only inspection of the player explicitly named by the user. */
public class PlayerRecordInspectionTest {
    @Test public void inspectQingEnOnly() throws Exception {
        var context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        JSONArray rows=new JSONArray();
        try(var store=new TrainingStore(context);
            Cursor c=store.getReadableDatabase().rawQuery("SELECT p.name,s.* FROM players p LEFT JOIN sessions s ON s.player_id=p.id WHERE p.name LIKE ? ORDER BY s.started_at",new String[]{"%球員A%"})) {
            while(c.moveToNext()) {
                JSONObject row=new JSONObject();
                for(int i=0;i<c.getColumnCount();i++)row.put(c.getColumnName(i),c.isNull(i)?JSONObject.NULL:c.getType(i)==Cursor.FIELD_TYPE_INTEGER?c.getLong(i):c.getString(i));
                if(!c.isNull(c.getColumnIndexOrThrow("id"))) {
                    var file=store.videoFile(c.getString(c.getColumnIndexOrThrow("video")));
                    row.put("video_exists",file!=null&&file.isFile());
                    if(file!=null&&file.isFile()) {
                        row.put("video_bytes",file.length());
                        try(var reader=new MediaMetadataRetriever()) {
                            reader.setDataSource(file.getAbsolutePath());
                            row.put("video_duration_ms",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                            row.put("video_width",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                            row.put("video_height",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                        } catch(RuntimeException e) {row.put("video_error",e.toString());}
                    }
                    row.put("points",store.shotPoints(c.getLong(c.getColumnIndexOrThrow("id"))).size());
                    String key=c.getLong(c.getColumnIndexOrThrow("id"))+"-"+c.getLong(c.getColumnIndexOrThrow("started_at"));
                    String album=context.getSharedPreferences("gallery-videos",0).getString(key,null);row.put("gallery_uri",album==null?JSONObject.NULL:album);
                    if(album!=null)try(var reader=new MediaMetadataRetriever()){reader.setDataSource(context,android.net.Uri.parse(album));row.put("gallery_duration_ms",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));}
                }
                rows.put(row);
            }
        }
        assertTrue("找不到球員A的資料",rows.length()>0);
        android.os.Bundle report=new android.os.Bundle();report.putString("qing_en_report",rows.toString(2));
        InstrumentationRegistry.getInstrumentation().sendStatus(0,report);
    }
}
