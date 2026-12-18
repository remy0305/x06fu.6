package com.swishai.mobile;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.time.*;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class TrainingStoreTest {
    private Context context;private TrainingStore store;private static final String DB="training-instrumentation.db";
    @Before public void open(){context=InstrumentationRegistry.getInstrumentation().getTargetContext();context.deleteDatabase(DB);store=new TrainingStore(context,DB);}
    @After public void close(){store.close();context.deleteDatabase(DB);}
    @Test public void editMoveTrashRestoreAndExpiryIncludeVideo()throws Exception{
        var a=store.addPlayer("甲");var b=store.addPlayer("乙");long id=store.start(a.id(),100000,ZoneId.of("Asia/Taipei"),new TrainingGoal(10,0,0,true));
        store.update(id,12,8,200000);var file=store.prepareVideo(id);Files.write(file.toPath(),new byte[]{1,2,3});store.finish(id,true,300000);
        store.saveShotPoints(id,java.util.List.of(new CourtShotTracker.ShotPoint(1,-2.,3.,"確認進球","測試")));assertEquals(1,store.shotPoints(id).size());
        store.edit(id,b.id(),"2026-10-18","加練","修正漏算",14,9,100000);assertTrue(store.results(a.id()).isEmpty());assertEquals(9,store.results(b.id()).get(0).made());assertTrue(store.get(id).edited());assertEquals(10,store.get(id).goal().shots());
        long deleted=400000;store.trash(id,deleted);assertTrue(store.results(b.id()).isEmpty());assertTrue(file.exists());store.restore(id,deleted+TrainingStore.RETENTION_MS-1);assertEquals(1,store.results(b.id()).size());
        store.trash(id,deleted);store.purgeExpired(deleted+TrainingStore.RETENTION_MS-1);assertTrue(file.exists());assertEquals(1,store.shotPoints(id).size());store.purgeExpired(deleted+TrainingStore.RETENTION_MS);assertFalse(file.exists());assertTrue(store.trash().isEmpty());assertTrue(store.shotPoints(id).isEmpty());
    }
    @Test public void restartPreservesInterruptedCountsAndTrainingDate(){var player=store.addPlayer("球員");long id=store.start(player.id(),Instant.parse("2026-10-18T16:30:00Z").toEpochMilli(),ZoneId.of("Asia/Taipei"));store.update(id,10,4,200000);store.close();store=new TrainingStore(context,DB);store.recoverInterrupted();assertEquals("interrupted",store.get(id).state());assertEquals(4,store.get(id).made());assertEquals("2026-10-19",store.get(id).day());}
    @Test public void versionOneUpgradeKeepsResults(){
        store.close();context.deleteDatabase(DB);SQLiteDatabase db=context.openOrCreateDatabase(DB,0,null);
        db.execSQL("CREATE TABLE players(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE)");db.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY AUTOINCREMENT,player_id INTEGER,started_at INTEGER,ended_at INTEGER,day TEXT,shots INTEGER,made INTEGER,state TEXT)");db.execSQL("INSERT INTO players VALUES(1,'舊球員')");db.execSQL("INSERT INTO sessions VALUES(1,1,1,2,'2026-10-01',10,6,'saved')");db.setVersion(1);db.close();store=new TrainingStore(context,DB);assertEquals(6,store.get(1).made());assertEquals("投籃訓練",store.get(1).title());
    }
    @Test(expected=IllegalArgumentException.class) public void invalidVideoPathRejected(){store.videoFile("../other.mp4");}
    @Test public void versionTwoUpgradeAddsShotChartWithoutChangingTotals(){var p=store.addPlayer("原有球員");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));store.update(id,10,6,2);store.finish(id,true,3);store.getWritableDatabase().execSQL("DROP TABLE shot_points");store.getWritableDatabase().setVersion(2);store.close();store=new TrainingStore(context,DB);assertEquals(6,store.get(id).made());assertTrue(store.shotPoints(id).isEmpty());store.saveShotPoints(id,java.util.List.of(new CourtShotTracker.ShotPoint(1,0.,4.,"確認未進","測試")));assertEquals(1,store.shotPoints(id).size());}
    @Test public void pointWriteFailureRollsBackCounts(){var p=store.addPlayer("球員");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));store.update(id,10,6,2);try{store.update(id,11,7,3,null,java.util.Collections.singletonList(null));fail("Invalid point must fail");}catch(NullPointerException expected){assertEquals(10,store.get(id).shots());assertEquals(6,store.get(id).made());assertTrue(store.shotPoints(id).isEmpty());}}
    @Test(expected=IllegalArgumentException.class) public void impossibleEditRejected(){var p=store.addPlayer("球員");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));store.finish(id,true,2);store.edit(id,p.id(),"2026-10-01","訓練","",1,2,0);}
    @Test(expected=IllegalArgumentException.class) public void expiredTrashCannotBeRestored(){var p=store.addPlayer("球員");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));store.finish(id,true,2);store.trash(id,1000);store.restore(id,1000+TrainingStore.RETENTION_MS);}
    @Test public void deletePlayerRestoresOnlyItsBatchAndPreservesOtherPlayers()throws Exception{
        var a=store.addPlayer("刪除球員");var b=store.addPlayer("保留球員");long old=store.start(a.id(),1,ZoneId.of("Asia/Taipei"));store.finish(old,true,2);store.trash(old,100);
        long current=store.start(a.id(),3,ZoneId.of("Asia/Taipei"));store.update(current,10,6,4);var file=store.prepareVideo(current);Files.write(file.toPath(),new byte[]{1,2,3});store.finish(current,true,5);
        long other=store.start(b.id(),6,ZoneId.of("Asia/Taipei"));store.finish(other,true,7);
        store.trashPlayer(a.id(),200);assertEquals(java.util.List.of(b),store.players());assertTrue(store.results(a.id()).isEmpty());assertEquals(1,store.deletedPlayers().size());assertTrue(file.exists());assertEquals(0,store.get(other).deletedAt());
        try{store.restore(current,201);fail("Restore the player first");}catch(IllegalArgumentException expected){}
        store.restorePlayer(a.id(),200+TrainingStore.RETENTION_MS-1);assertEquals(2,store.players().size());assertEquals(6,store.results(a.id()).get(0).made());assertEquals(100,store.get(old).deletedAt());assertTrue(file.exists());file.delete();
    }
    @Test public void deletedPlayerExpiresAtThirtyDaysWithPrivateVideoAndPoints()throws Exception{
        var p=store.addPlayer("刪除到期");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));var file=store.prepareVideo(id);Files.write(file.toPath(),new byte[]{1,2,3});store.finish(id,true,2);store.saveShotPoints(id,java.util.List.of(new CourtShotTracker.ShotPoint(1,0.,1.,"確認進球","舊資料")));
        store.trashPlayer(p.id(),1000);store.purgeExpired(1000+TrainingStore.RETENTION_MS-1);assertEquals(1,store.deletedPlayers().size());assertTrue(file.exists());
        try{store.restorePlayer(p.id(),1000+TrainingStore.RETENTION_MS);fail("Expired player cannot restore");}catch(IllegalArgumentException expected){}
        store.purgeExpired(1000+TrainingStore.RETENTION_MS);assertTrue(store.deletedPlayers().isEmpty());assertTrue(store.trash().isEmpty());assertFalse(file.exists());assertTrue(store.shotPoints(id).isEmpty());
    }
    @Test public void activePlayerDeletionRollsBackAndDeletedPlayerCannotTrain(){
        var p=store.addPlayer("訓練球員");long id=store.start(p.id(),1,ZoneId.of("Asia/Taipei"));
        try{store.trashPlayer(p.id(),100);fail("Active training must be saved first");}catch(IllegalArgumentException expected){assertEquals(1,store.players().size());assertEquals(0,store.get(id).deletedAt());}
        store.finish(id,true,2);store.trashPlayer(p.id(),100);
        try{store.start(p.id(),200,ZoneId.of("Asia/Taipei"));fail("Deleted player cannot train");}catch(IllegalArgumentException expected){}
        try{store.edit(id,p.id(),"2026-10-20","訓練","",1,1,100);fail("Deleted player cannot receive records");}catch(IllegalArgumentException expected){}
    }
    @Test public void versionThreeMigrationPreservesPlayerAndResult()throws Exception{
        var definitions=new java.util.ArrayList<String>();try(var rows=store.getReadableDatabase().rawQuery("SELECT name,sql FROM sqlite_master WHERE type='table' AND name IN ('players','sessions','shot_points')",null)){while(rows.moveToNext())definitions.add(rows.getString(0).equals("players")?"CREATE TABLE players(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE)":rows.getString(1));}
        store.close();context.deleteDatabase(DB);var db=context.openOrCreateDatabase(DB,0,null);for(String sql:definitions)db.execSQL(sql);
        db.execSQL("INSERT INTO players(id,name) VALUES(123,'原有球員')");db.execSQL("INSERT INTO sessions(id,player_id,started_at,ended_at,day,shots,made,state) VALUES(456,123,1,2,'2026-10-20',10,6,'saved')");db.setVersion(3);db.close();
        store=new TrainingStore(context,DB);assertEquals(4,store.getReadableDatabase().getVersion());assertEquals("原有球員",store.players().get(0).name());assertEquals(6,store.get(456).made());store.trashPlayer(123,100);assertTrue(store.players().isEmpty());store.restorePlayer(123,101);assertEquals(6,store.results(123).get(0).made());
    }
}
