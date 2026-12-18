package com.swishai.mobile;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.io.File;
import java.time.*;
import java.util.*;

/** Local training data and its private video files share one lifecycle. */
public final class TrainingStore extends SQLiteOpenHelper {
    public static final long RETENTION_MS=30L*24*60*60*1000;
    public record Player(long id,String name) { @Override public String toString(){return name;} }
    public record DeletedPlayer(Player player,long deletedAt) {}
    private final File videoDirectory;
    public TrainingStore(Context context){this(context,"training.db");}
    TrainingStore(Context context,String name){super(context,name,null,5);videoDirectory=new File(context.getFilesDir(),name.equals("training.db")?"training-videos":"test-"+name);}
    @Override public void onConfigure(SQLiteDatabase db){db.setForeignKeyConstraintsEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE players (id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,deleted_at INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT,player_id INTEGER NOT NULL REFERENCES players(id),started_at INTEGER NOT NULL,ended_at INTEGER NOT NULL,day TEXT NOT NULL,shots INTEGER NOT NULL DEFAULT 0 CHECK(shots>=0),made INTEGER NOT NULL DEFAULT 0 CHECK(made>=0 AND made<=shots),state TEXT NOT NULL CHECK(state IN ('active','saved','interrupted')))");
        db.execSQL("CREATE INDEX sessions_player_day ON sessions(player_id,day)");addDetails(db);addShotPoints(db);addShotMetrics(db);
    }
    private void addDetails(SQLiteDatabase db){
        for(String column:new String[]{"title TEXT NOT NULL DEFAULT '投籃訓練'","note TEXT NOT NULL DEFAULT ''","duration_ms INTEGER NOT NULL DEFAULT 0","goal_shots INTEGER NOT NULL DEFAULT 0","goal_made INTEGER NOT NULL DEFAULT 0","goal_seconds INTEGER NOT NULL DEFAULT 0","goal_all INTEGER NOT NULL DEFAULT 1","reached_ms INTEGER NOT NULL DEFAULT -1","before_shots INTEGER NOT NULL DEFAULT 0","before_made INTEGER NOT NULL DEFAULT 0","video TEXT NOT NULL DEFAULT ''","deleted_at INTEGER NOT NULL DEFAULT 0","edited INTEGER NOT NULL DEFAULT 0"})db.execSQL("ALTER TABLE sessions ADD COLUMN "+column);
    }
    private void addShotPoints(SQLiteDatabase db){db.execSQL("CREATE TABLE shot_points (session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,shot_id INTEGER NOT NULL,x REAL,y REAL,outcome TEXT NOT NULL,reason TEXT NOT NULL,PRIMARY KEY(session_id,shot_id))");}
    /** v5: one row per counted shot with the AI outcome, the player's correction and MediaPipe measurements. */
    private void addShotMetrics(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS shot_metrics (session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,shot_id INTEGER NOT NULL,t REAL NOT NULL,ai_outcome TEXT NOT NULL,user_outcome TEXT,source TEXT NOT NULL DEFAULT '',knee REAL,dip REAL,elbow REAL,forearm REAL,height REAL,PRIMARY KEY(session_id,shot_id))");}
    public record ShotRecord(int shotId,double time,String aiOutcome,String userOutcome,String source,ShotPose.Metrics metrics) {
        public String outcome(){return userOutcome!=null?userOutcome:aiOutcome;}
        public ShotReport.Row row(){return new ShotReport.Row(shotId,time,outcome(),metrics);}
    }
    /** Replaces the AI rows of a session; a correction the player already made is kept. */
    public synchronized void saveShotMetrics(long sessionId,List<ShotRecord> shots){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            Map<Integer,String> corrections=new HashMap<>();
            try(Cursor c=db.rawQuery("SELECT shot_id,user_outcome FROM shot_metrics WHERE session_id=? AND user_outcome IS NOT NULL",new String[]{""+sessionId})){while(c.moveToNext())corrections.put(c.getInt(0),c.getString(1));}
            db.delete("shot_metrics","session_id=?",new String[]{""+sessionId});
            for(ShotRecord r:shots){ContentValues v=new ContentValues();v.put("session_id",sessionId);v.put("shot_id",r.shotId());v.put("t",r.time());v.put("ai_outcome",r.aiOutcome());
                String user=r.userOutcome()!=null?r.userOutcome():corrections.get(r.shotId());if(user!=null)v.put("user_outcome",user);v.put("source",r.source()==null?"":r.source());
                ShotPose.Metrics m=r.metrics();v.put("knee",m.knee());v.put("dip",m.dipToRelease());v.put("elbow",m.elbow());v.put("forearm",m.forearm());v.put("height",m.height());
                db.insertOrThrow("shot_metrics",null,v);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public synchronized List<ShotRecord> shotMetrics(long sessionId){
        List<ShotRecord> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT shot_id,t,ai_outcome,user_outcome,source,knee,dip,elbow,forearm,height FROM shot_metrics WHERE session_id=? ORDER BY shot_id",new String[]{""+sessionId})){
            while(c.moveToNext())rows.add(new ShotRecord(c.getInt(0),c.getDouble(1),c.getString(2),c.isNull(3)?null:c.getString(3),c.getString(4),
                new ShotPose.Metrics(c.isNull(5)?null:c.getDouble(5),c.isNull(6)?null:c.getDouble(6),c.isNull(7)?null:c.getDouble(7),c.isNull(8)?null:c.getDouble(8),c.isNull(9)?null:c.getDouble(9))));
        }return rows;
    }
    /** The player's own call on one shot; the session's made count follows, and the round is marked edited. */
    public synchronized void confirmShot(long sessionId,int shotId,boolean made){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            String before=null,ai=null;
            try(Cursor c=db.rawQuery("SELECT ai_outcome,user_outcome FROM shot_metrics WHERE session_id=? AND shot_id=?",new String[]{""+sessionId,""+shotId})){if(!c.moveToFirst())throw new IllegalArgumentException("找不到這一球");ai=c.getString(0);before=c.isNull(1)?ai:c.getString(1);}
            String after=made?ShotReport.MADE:ShotReport.MISSED;
            ContentValues v=new ContentValues();v.put("user_outcome",after);db.update("shot_metrics",v,"session_id=? AND shot_id=?",new String[]{""+sessionId,""+shotId});
            int delta=(ShotReport.MADE.equals(after)?1:0)-(ShotReport.MADE.equals(before)?1:0);
            if(delta!=0)db.execSQL("UPDATE sessions SET made=MAX(0,MIN(shots,made+?)),edited=1 WHERE id=?",new Object[]{delta,sessionId});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){if(oldVersion<5)addShotMetrics(db);if(oldVersion==1)addDetails(db);if(oldVersion<3)addShotPoints(db);if(oldVersion<4){boolean exists=false;try(Cursor c=db.rawQuery("PRAGMA table_info(players)",null)){while(c.moveToNext())exists|=c.getString(1).equals("deleted_at");}if(!exists)db.execSQL("ALTER TABLE players ADD COLUMN deleted_at INTEGER NOT NULL DEFAULT 0");}}
    public synchronized void saveShotPoints(long sessionId,List<CourtShotTracker.ShotPoint> points){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{
            db.delete("shot_points","session_id=?",new String[]{""+sessionId});
            for(var p:points){ContentValues v=new ContentValues();v.put("session_id",sessionId);v.put("shot_id",p.shotId());v.put("x",p.x());v.put("y",p.y());v.put("outcome",p.outcome());v.put("reason",p.reason());db.insertOrThrow("shot_points",null,v);}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    /** 1.10：使用者標記（或訓練中預設）的出手位置，公尺座標；spot 為 null 時清除這一球的位置。 */
    public synchronized void setShotSpot(long sessionId,int shotId,ShotSpot.Spot spot,String reason){
        SQLiteDatabase db=getWritableDatabase();
        if(spot==null){db.delete("shot_points","session_id=? AND shot_id=?",new String[]{""+sessionId,""+shotId});return;}
        String outcome=ShotReport.UNSURE;
        try(Cursor c=db.rawQuery("SELECT COALESCE(user_outcome,ai_outcome) FROM shot_metrics WHERE session_id=? AND shot_id=?",new String[]{""+sessionId,""+shotId})){if(c.moveToFirst())outcome=c.getString(0);}
        ContentValues v=new ContentValues();v.put("session_id",sessionId);v.put("shot_id",shotId);v.put("x",spot.x());v.put("y",spot.y());v.put("outcome",outcome);v.put("reason",reason);
        db.insertWithOnConflict("shot_points",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    /** shotId → 位置（只含有位置的球）。 */
    public synchronized Map<Integer,ShotSpot.Spot> shotSpots(long sessionId){
        Map<Integer,ShotSpot.Spot> out=new HashMap<>();
        for(var p:shotPoints(sessionId))if(p.x()!=null&&p.y()!=null)out.put(p.shotId(),new ShotSpot.Spot(p.x(),p.y()));
        return out;
    }
    public synchronized List<CourtShotTracker.ShotPoint> shotPoints(long sessionId){
        List<CourtShotTracker.ShotPoint> points=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT shot_id,x,y,outcome,reason FROM shot_points WHERE session_id=? ORDER BY shot_id",new String[]{""+sessionId})){
            while(c.moveToNext())points.add(new CourtShotTracker.ShotPoint(c.getInt(0),c.isNull(1)?null:c.getDouble(1),c.isNull(2)?null:c.getDouble(2),c.getString(3),c.getString(4)));
        }return points;
    }
    public synchronized List<Player> players(){
        List<Player> result=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name FROM players WHERE deleted_at=0 ORDER BY id",null)){while(c.moveToNext())result.add(new Player(c.getLong(0),c.getString(1)));}return result;
    }
    public synchronized List<DeletedPlayer> deletedPlayers(){List<DeletedPlayer> result=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name,deleted_at FROM players WHERE deleted_at>0 ORDER BY deleted_at DESC,id DESC",null)){while(c.moveToNext())result.add(new DeletedPlayer(new Player(c.getLong(0),c.getString(1)),c.getLong(2)));}return result;}
    private long playerDeletedAt(long id){try(Cursor c=getReadableDatabase().rawQuery("SELECT deleted_at FROM players WHERE id=?",new String[]{""+id})){if(!c.moveToFirst())throw new IllegalArgumentException("找不到球員");return c.getLong(0);}}
    private void requireActivePlayer(long id){if(playerDeletedAt(id)>0)throw new IllegalArgumentException("球員已在垃圾桶，請先還原球員");}
    public synchronized void trashPlayer(long id,long now){
        if(now<=0)throw new IllegalArgumentException("無效刪除時間");SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{requireActivePlayer(id);try(Cursor c=db.rawQuery("SELECT 1 FROM sessions WHERE player_id=? AND state='active' LIMIT 1",new String[]{""+id})){if(c.moveToFirst())throw new IllegalArgumentException("球員仍在訓練，請先結束並儲存");}
            ContentValues values=new ContentValues();values.put("deleted_at",now);db.update("players",values,"id=?",new String[]{""+id});db.update("sessions",values,"player_id=? AND deleted_at=0",new String[]{""+id});db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public synchronized void restorePlayer(long id,long now){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{long deleted=playerDeletedAt(id);if(deleted<=0||now-deleted>=RETENTION_MS)throw new IllegalArgumentException("球員已過 30 天還原期限");
            ContentValues values=new ContentValues();values.put("deleted_at",0);db.update("players",values,"id=?",new String[]{""+id});db.update("sessions",values,"player_id=? AND deleted_at=?",new String[]{""+id,""+deleted});db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private static String playerName(String raw){String name=raw.strip();if(name.isEmpty()||name.codePointCount(0,name.length())>30)throw new IllegalArgumentException("請輸入 1～30 字的姓名或暱稱");return name;}
    public synchronized Player addPlayer(String raw){
        String name=playerName(raw);ContentValues values=new ContentValues();values.put("name",name);
        try{return new Player(getWritableDatabase().insertOrThrow("players",null,values),name);}catch(SQLiteConstraintException e){throw new IllegalArgumentException("這個姓名已存在；若在垃圾桶可先還原，或加上暱稱區分",e);}
    }
    public synchronized void renamePlayer(long id,String raw){
        requireActivePlayer(id);
        ContentValues v=new ContentValues();v.put("name",playerName(raw));
        try{getWritableDatabase().update("players",v,"id=?",new String[]{""+id});}catch(SQLiteConstraintException e){throw new IllegalArgumentException("這個姓名已存在",e);}
    }
    public synchronized long start(long playerId,long now,ZoneId zone){return start(playerId,now,zone,new TrainingGoal(0,0,0,true));}
    public synchronized long start(long playerId,long now,ZoneId zone,TrainingGoal goal){
        requireActivePlayer(playerId);
        ContentValues v=new ContentValues();v.put("player_id",playerId);v.put("started_at",now);v.put("ended_at",now);v.put("day",Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString());v.put("state","active");
        v.put("goal_shots",goal.shots());v.put("goal_made",goal.made());v.put("goal_seconds",goal.seconds());v.put("goal_all",goal.all()?1:0);
        return getWritableDatabase().insertOrThrow("sessions",null,v);
    }
    public synchronized void update(long id,int shots,int made,long now){update(id,shots,made,now,null);}
    public synchronized void update(long id,int shots,int made,long now,TrainingProgress progress,List<CourtShotTracker.ShotPoint> points){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{update(id,shots,made,now,progress);if(points!=null)saveShotPoints(id,points);db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    public synchronized void update(long id,int shots,int made,long now,TrainingProgress progress){
        if(shots<0||made<0||made>shots)throw new IllegalArgumentException("無效的投籃統計");
        ContentValues v=new ContentValues();v.put("shots",shots);v.put("made",made);v.put("ended_at",now);
        if(progress!=null){v.put("duration_ms",progress.elapsed(android.os.SystemClock.elapsedRealtime()));v.put("reached_ms",progress.reachedMs());v.put("before_shots",progress.beforeShots());v.put("before_made",progress.beforeMade());}
        getWritableDatabase().update("sessions",v,"id=? AND state='active'",new String[]{""+id});
    }
    public synchronized void finish(long id,boolean save,long now){
        if(save){ContentValues v=new ContentValues();v.put("state","saved");v.put("ended_at",now);getWritableDatabase().update("sessions",v,"id=? AND state='active'",new String[]{""+id});}
        else trash(id,now);
    }
    public synchronized void recoverInterrupted(){getWritableDatabase().execSQL("UPDATE sessions SET state='interrupted' WHERE state='active'");}
    private static final String COLUMNS="id,player_id,started_at,ended_at,day,shots,made,state,title,note,duration_ms,goal_shots,goal_made,goal_seconds,goal_all,reached_ms,before_shots,before_made,video,deleted_at,edited";
    private TrainingStats.Result read(Cursor c){return new TrainingStats.Result(c.getLong(0),c.getLong(1),c.getLong(2),c.getLong(3),c.getString(4),c.getInt(5),c.getInt(6),c.getString(7),c.getString(8),c.getString(9),c.getLong(10),new TrainingGoal(c.getInt(11),c.getInt(12),c.getInt(13),c.getInt(14)!=0),c.getLong(15),c.getInt(16),c.getInt(17),c.getString(18),c.getLong(19),c.getInt(20)!=0);}
    public synchronized List<TrainingStats.Result> results(long playerId){return query("player_id=? AND deleted_at=0",new String[]{""+playerId});}
    public synchronized List<TrainingStats.Result> trash(){return query("deleted_at>0",null);}
    private List<TrainingStats.Result> query(String where,String[] args){
        List<TrainingStats.Result> result=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT "+COLUMNS+" FROM sessions WHERE "+where+" ORDER BY day DESC,started_at DESC,id DESC",args)){while(c.moveToNext())result.add(read(c));}return result;
    }
    public synchronized TrainingStats.Result get(long id){var rows=query("id=?",new String[]{""+id});if(rows.isEmpty())throw new IllegalArgumentException("找不到紀錄");return rows.get(0);}
    public synchronized void edit(long id,long playerId,String date,String title,String note,int shots,int made,long durationMs){
        requireActivePlayer(playerId);
        LocalDate.parse(date);if(title.strip().isEmpty()||title.length()>80||note.length()>2000)throw new IllegalArgumentException("訓練名稱限 1～80 字，備註最多 2000 字");
        if(shots<0||made<0||made>shots||durationMs<0||durationMs>7L*86400*1000)throw new IllegalArgumentException("進球不可大於出手，時間與球數不可為負數");
        ContentValues v=new ContentValues();v.put("player_id",playerId);v.put("day",date);v.put("title",title.strip());v.put("note",note);v.put("shots",shots);v.put("made",made);v.put("duration_ms",durationMs);v.put("edited",1);
        if(getWritableDatabase().update("sessions",v,"id=? AND deleted_at=0 AND state!='active'",new String[]{""+id})!=1)throw new IllegalArgumentException("這筆紀錄目前無法編輯");
    }
    public synchronized void trash(long id,long now){ContentValues v=new ContentValues();v.put("deleted_at",now);v.put("state","saved");getWritableDatabase().update("sessions",v,"id=? AND deleted_at=0",new String[]{""+id});}
    public synchronized void restore(long id,long now){
        var r=get(id);if(r.deletedAt()<=0||now-r.deletedAt()>=RETENTION_MS)throw new IllegalArgumentException("紀錄已過 30 天還原期限");
        requireActivePlayer(r.playerId());
        ContentValues v=new ContentValues();v.put("deleted_at",0);getWritableDatabase().update("sessions",v,"id=?",new String[]{""+id});
    }
    public synchronized void purgeExpired(long now){
        for(var r:trash())if(now-r.deletedAt()>=RETENTION_MS){File file=videoFile(r.video());if(file==null||!file.exists()||file.delete())getWritableDatabase().delete("sessions","id=? AND deleted_at=?",new String[]{""+r.id(),""+r.deletedAt()});}
        getWritableDatabase().delete("players","deleted_at>0 AND deleted_at<=? AND NOT EXISTS (SELECT 1 FROM sessions WHERE sessions.player_id=players.id)",new String[]{""+(now-RETENTION_MS)});
    }
    public File videoFile(String name){
        if(name==null||name.isEmpty())return null;
        if(!name.matches("training-[0-9]+\\.mp4"))throw new IllegalArgumentException("無效的影片路徑");return new File(videoDirectory,name);
    }
    public synchronized File prepareVideo(long id){
        if(!videoDirectory.isDirectory()&&!videoDirectory.mkdirs())throw new IllegalStateException("無法建立影片資料夾");
        String name="training-"+id+".mp4";ContentValues v=new ContentValues();v.put("video",name);getWritableDatabase().update("sessions",v,"id=? AND state='active'",new String[]{""+id});return videoFile(name);
    }
}
