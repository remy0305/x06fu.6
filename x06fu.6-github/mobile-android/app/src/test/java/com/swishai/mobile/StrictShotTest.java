package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** 1.9：假球過濾、防瞬移、嚴格出手判定、兩段式合併。座標系 640x360，籃框寬 20 px（遠距離）。 */
public class StrictShotTest {
    static final Detection RIM=new Detection(3,.8f,300,100,320,116);   // 框寬 20，entryLine=103.2，框底 116
    static Detection ball(float x,float y){return new Detection(0,.8f,x-4,y-4,x+4,y+4);}
    static DetectionConfig strict(String... kv){
        Properties p=new Properties();for(int i=0;i<kv.length;i+=2)p.setProperty(kv[i],kv[i+1]);
        DetectionConfig c=DetectionConfig.defaults();c.apply(p);return c;
    }
    static List<Detection> with(Detection... extra){List<Detection> l=new ArrayList<>(List.of(RIM));l.addAll(List.of(extra));return l;}
    /** 一條真實投籃：從 (200,260) 出手，頂點在框上方，落進籃框後掉到框下。8 FPS。 */
    static float[][] shot(){
        List<float[]> out=new ArrayList<>();
        for(int i=0;i<=14;i++){double t=i/8.0;float x=(float)(200+110*t/1.1);float y=(float)(260-420*t+250*t*t);
            if(x>310)x=310; out.add(new float[]{x,y});}
        return out.toArray(new float[0][]);
    }
    static void run(AnalysisEngine e,float[][] path,double start,Detection... extra){
        for(int i=0;i<path.length;i++){List<Detection> d=with(extra);if(path[i]!=null){d=new ArrayList<>(d);d.add(ball(path[i][0],path[i][1]));}
            e.update(d,null,start+i/8.0,640,360);}
    }

    @Test public void realParabolaCountsOnce(){
        AnalysisEngine e=new AnalysisEngine(strict());
        for(int i=0;i<6;i++)e.update(with(),null,i/8.0,640,360);   // 先鎖定籃框
        run(e,shot(),1);
        assertEquals(1,e.shots.size());assertEquals("STRICT_ARC",e.shots.get(0).source);
        assertTrue("出手時間應是上升起點，早於確認時間",e.shots.get(0).time<1+14/8.0);
    }
    @Test public void staticBackboardMarkPlusDribbleIsNotAShot(){
        // 紅框（靜止）在框上方 + 球員在框下運球：舊版會把「上一幀在上、下一幀在下」算成出手
        AnalysisEngine e=new AnalysisEngine(strict());
        Detection mark=new Detection(0,.5f,306,80,314,88);
        for(int i=0;i<16;i++)e.update(with(mark),null,i/8.0,640,360);
        for(int i=0;i<40;i++){float y=(i%4<2)?200+30*(i%2):240-30*(i%2);e.update(with(mark,ball(312,y)),null,2+i/8.0,640,360);}
        assertEquals(0,e.shots.size());assertEquals(0,e.made);
        assertFalse(e.ballFilter.fakeSpots().isEmpty());
    }
    @Test public void legacyEngineCountsTheSameFakeCrossing(){
        // 對照組：舊版判定會被「框上的假球 → 框下的另一顆球」騙
        AnalysisEngine e=new AnalysisEngine();
        e.update(with(),null,0,640,360);
        float[][] fake={{310,85},{310,108},{310,113},{310,125}};
        for(int i=0;i<fake.length;i++)e.update(with(ball(fake[i][0],fake[i][1])),null,.1+i*.05,640,360);
        AnalysisEngine strictEngine=new AnalysisEngine(strict());
        strictEngine.update(with(),null,0,640,360);
        for(int i=0;i<fake.length;i++)strictEngine.update(with(ball(fake[i][0],fake[i][1])),null,.1+i*.05,640,360);
        assertEquals(0,strictEngine.shots.size());assertEquals(0,strictEngine.made);
        assertTrue("舊版應會誤算（若此行失敗代表舊版已不會被騙，可刪除此對照）",e.shots.size()>=1);
    }
    @Test public void manualMaskRemovesBall(){
        DetectionConfig c=strict("ballMaskRects","0.46,0.2,0.5,0.26");
        BallFilter f=new BallFilter(c);
        List<Detection> out=f.apply(List.of(new Detection(0,.9f,300,80,308,88),RIM,ball(100,100)),0,640,360,null);
        assertEquals(2,out.size());assertEquals(1,f.maskedLastFrame);
    }
    @Test public void staticNeedsBothFramesAndSeconds(){
        BallFilter f=new BallFilter(strict("staticFrames","6","staticMinSeconds","1.0"));
        Detection still=ball(100,100);
        for(int i=0;i<6;i++)assertEquals(1,f.apply(List.of(still),i*.05,640,360,null).size()); // 6 次但只有 0.25 秒：不算
        for(int i=6;i<30;i++)f.apply(List.of(still),i*.05,640,360,null);
        assertEquals(0,f.apply(List.of(still),1.5,640,360,null).size());
        assertEquals(1,f.apply(List.of(ball(200,100)),1.55,640,360,null).size()); // 別處的球不受影響
    }
    @Test public void movingBallIsNeverStatic(){
        BallFilter f=new BallFilter(strict());
        for(int i=0;i<40;i++)assertEquals(1,f.apply(List.of(ball(100+i*3,100)),i*.1,640,360,null).size());
    }
    @Test public void teleportStartsNewTrack(){
        AnalysisEngine e=new AnalysisEngine(strict());
        e.update(with(),null,0,640,360);
        e.update(with(ball(310,80)),null,.1,640,360);int first=e.trackId;
        e.update(with(ball(310,200)),null,.225,640,360); // 0.125 秒跳 120 px = 48 框寬/秒（舊版追蹤門檻 154 px 會接受）
        assertNotEquals(first,e.trackId);assertEquals(1,e.trail.size());
    }
    @Test public void ballThatNeverClearsRimIsNotAShot(){
        // 往上拋但沒超過籃框高度（傳球、抬手）：不算
        AnalysisEngine e=new AnalysisEngine(strict());
        for(int i=0;i<6;i++)e.update(with(),null,i/8.0,640,360);
        float[][] low={{200,260},{210,220},{220,190},{230,175},{240,180},{250,200},{260,240},{270,280}};
        run(e,low,1);
        assertEquals(0,e.shots.size());
    }
    @Test public void aboveFramesRequirementIsAdjustable(){
        // 只在框上停 1 幀：minAboveFrames=3 時不算，=1 時算
        float[][] quick={{290,250},{293,200},{296,150},{300,95},{304,140},{306,180},{308,220}};
        for(int need:new int[]{1,3}){
            AnalysisEngine e=new AnalysisEngine(strict("minAboveFrames",String.valueOf(need),"minBelowFrames","2"));
            for(int i=0;i<6;i++)e.update(with(),null,i/8.0,640,360);
            run(e,quick,1);
            assertEquals("minAboveFrames="+need,need==1?1:0,e.shots.size());
        }
    }
    @Test public void configRejectsBadValuesKeepsDefaults(){
        DetectionConfig c=strict("minAboveFrames","abc","noSuchKey","1","ballMaskRects","0,0,1");
        assertEquals(2,c.minAboveFrames);assertEquals(3,c.warnings.size());assertTrue(c.masks().isEmpty());
    }
    @Test public void roiIsSquareAroundRimInHighRes(){
        DetectionConfig c=DetectionConfig.defaults();
        HoopFocus.Region r=TwoStage.roi(RIM,2f,1280,720,c);
        assertEquals(r.width(),r.height());
        assertTrue(r.width()>=c.roiMinSide);
        assertTrue(r.left()<=600&&r.right()>=640&&r.top()<=200&&r.bottom()>=232);
    }
    @Test public void roiMergePrefersHighResBox(){
        Detection fullRim=new Detection(3,.3f,300,100,321,117),roiRim=new Detection(3,.9f,301,101,320,116);
        Detection fullBall=ball(100,200),roiBall=ball(310,90);
        List<Detection> m=TwoStage.merge(List.of(fullRim,fullBall),List.of(roiRim,roiBall),new HoopFocus.Region(250,40,370,160),.3f);
        assertEquals(3,m.size());assertTrue(m.contains(roiRim));assertFalse(m.contains(fullRim));assertTrue(m.contains(fullBall));
    }

    @Test public void ballHiddenAtRimAfterFullArcCounts(){
        // 從後方拍：球上升、超過籃框、落到框口後被籃網擋住，再也看不到框下
        AnalysisEngine e=new AnalysisEngine(strict());
        for(int i=0;i<6;i++)e.update(with(),null,i/8.0,640,360);
        float[][] hidden={{310,250},{310,200},{310,150},{310,95},{310,80},{310,78},{310,85},{310,97},{310,104},null,null,null,null,null,null,null};
        run(e,hidden,1);
        assertEquals(1,e.shots.size());
        AnalysisEngine off=new AnalysisEngine(strict("rimArrivalCountsAsBelow","false"));
        for(int i=0;i<6;i++)off.update(with(),null,i/8.0,640,360);
        run(off,hidden,1);
        assertEquals(0,off.shots.size());
    }
    @Test public void briefAmbiguityKeepsSameBallIdentity(){
        AnalysisEngine e=new AnalysisEngine(strict());
        e.update(with(),null,0,640,360);
        e.update(with(ball(200,200)),null,.1,640,360);int id=e.trackId;
        e.update(with(ball(205,190),ball(212,190)),null,.225,640,360); // 兩個很近的框：舊邏輯清空軌跡
        e.update(with(ball(210,180)),null,.35,640,360);
        assertEquals(id,e.trackId);
    }
    @Test public void nestedBoxesAreOneBall(){
        AnalysisEngine e=new AnalysisEngine(strict());
        e.update(with(),null,0,640,360);
        e.update(with(ball(200,200)),null,.1,640,360);
        Detection big=new Detection(0,.4f,193,183,207,197),tiny=new Detection(0,.4f,199,189,203,193);
        assertNotNull(e.updateBall(List.of(big,tiny),.225,640,360));
    }

    @Test public void lowFpsNeedsFewerFramesButStillRejectsDribble(){
        // 手機實際約 3.5 FPS：框上／框下各只看到 1 次也要算出手
        AnalysisEngine e=new AnalysisEngine(strict());
        double dt=1/3.5;
        for(int i=0;i<6;i++)e.update(with(),null,i*dt,640,360);
        float[][] sparse={{250,250},{280,160},{300,90},{308,160},{310,240}};
        for(int i=0;i<sparse.length;i++)e.update(with(ball(sparse[i][0],sparse[i][1])),null,2+i*dt,640,360);
        assertEquals(1,e.shots.size());
        // 同樣低 FPS：紅框（靜止）＋籃下運球仍然不算
        AnalysisEngine d=new AnalysisEngine(strict());
        Detection mark=new Detection(0,.5f,306,80,314,88);
        for(int i=0;i<10;i++)d.update(with(mark),null,i*dt,640,360);
        for(int i=0;i<30;i++){float y=(i%2==0)?200:240;d.update(with(mark,ball(312,y)),null,3+i*dt,640,360);}
        assertEquals(0,d.shots.size());
    }
}
