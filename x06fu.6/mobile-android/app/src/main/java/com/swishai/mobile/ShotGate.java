package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/**
 * 1.9 問題 3：嚴格出手判定。只看「同一顆球」（AnalysisEngine 的同一個 trackId）的連續軌跡：
 *   1. 上升：至少 minRiseFrames 次連續往上，總上升 ≥ minRiseRims 個框寬（出手點 = 上升起點）
 *   2. 超過籃框高度：在框上方區域連續 ≥ minAboveFrames 幀
 *   3. 往下：再進入框下判定區連續 ≥ minBelowFrames 幀（球進網被擋住時，可由同一軌跡的穿框進球代替）
 * 三段都在 maxFlightSeconds 內完成才算一次出手。換了一顆球（防瞬移切斷軌跡）就整個重來，
 * 所以「紅框在上 → 籃下運球在下」這種兩個不同物體拼出來的路徑永遠湊不齊。
 */
public final class ShotGate {
    public enum Phase { WAIT_RISE, RISEN, ABOVE_DONE }
    public record Confirmed(double releaseTime,double confirmTime,float releaseX,float releaseY,String how) {}

    private final DetectionConfig cfg;
    public Phase phase=Phase.WAIT_RISE;
    public String reason="等待球上升";
    private int track=-1;
    private Point previous,riseStart;
    private int riseRun,aboveRun,belowRun;
    private double releaseTime=-100,lastConfirm=-100;
    private float releaseX,releaseY;
    private boolean handOk=true,distanceOk=true,arrivedAtRim,firstPoint;

    public ShotGate(DetectionConfig cfg){this.cfg=cfg;}
    /**
     * 1.12.2：手機實際每秒只分析 3～4 張（每張跑 2 次模型），球在空中可能只被看到 1～2 次。
     * 「連續 N 幀」原本以每秒 8 張調校，這裡依實測的分析間隔自動換算：8 FPS 用 N，4 FPS 約 N/2，最少 1。
     */
    private double lastCall=-100,dtEma=.125;
    private int need(int n){double fps=1/Math.max(.02,dtEma);return Math.max(1,(int)Math.round(n*Math.min(1,fps/cfg.referenceFps)));}

    public void reset(){track=-1;restart();lastConfirm=-100;}
    private void restart(){phase=Phase.WAIT_RISE;previous=riseStart=null;riseRun=aboveRun=belowRun=0;releaseTime=-100;handOk=distanceOk=true;arrivedAtRim=false;reason="等待球上升";}

    /** 給疊圖顯示目前進度。 */
    public String progress(){
        return switch(phase){
            case WAIT_RISE->"上升 "+riseRun+"/"+need(cfg.minRiseFrames);
            case RISEN->"框上 "+aboveRun+"/"+need(cfg.minAboveFrames);
            case ABOVE_DONE->"框下 "+belowRun+"/"+need(cfg.minBelowFrames);
        };
    }

    /**
     * @param trackId 球的追蹤編號；變了代表是另一顆球（或追丟後重新開始）
     * @param ball 本幀追蹤到的球心；null = 本幀沒有同一顆球
     * @param hoop 目前鎖定的籃框；null = 沒有籃框就不判定
     * @param netMade 本幀穿框判定（ShotDebug）確認進球
     */
    public Confirmed update(double t,int trackId,Point ball,Detection hoop,Arm arm,boolean netMade){
        double dt=t-lastCall;lastCall=t;if(dt>0&&dt<1)dtEma=.8*dtEma+.2*dt;
        if(hoop==null||hoop.width()<2){if(phase!=Phase.WAIT_RISE)reason="籃框遺失，重來";restart();return null;}
        float w=hoop.width();
        // 進網被遮住時，穿框證據可以代替框下 N 幀（必須是已經完成上升＋框上的同一段軌跡）
        if(netMade&&phase==Phase.ABOVE_DONE&&cfg.netCrossingCountsAsBelow&&t-releaseTime<=cfg.maxFlightSeconds)return confirm(t,"穿框確認進球");
        if(ball==null){
            if(previous!=null&&t-previous.t()>cfg.maxGapSeconds){
                if(occludedAtRim(t))return confirm(t,"落到籃框高度後被籃網／籃板遮住");
                reason="球追丟超過 "+cfg.maxGapSeconds+" 秒，重來";restart();
            }
            return null;
        }
        // 1.12：落到框口後消失一段時間（≥0.3 秒）再出現（多半已在別處：被搶籃板、彈出去、開始運球），
        // 遠距離時下一個點常被誤接成同一顆球，所以「消失」本身就足以確認這次出手。
        if(previous!=null&&t-previous.t()>=.3&&occludedAtRim(t)){
            Confirmed hidden=confirm(t,"落到籃框高度後被籃網／籃板遮住");
            track=trackId;restart();previous=ball;return hidden;
        }
        if(trackId!=track){
            Confirmed hidden=occludedAtRim(t)?confirm(t,"落到籃框高度後被籃網／籃板遮住"):null;
            track=trackId;restart();firstPoint=true;reason="新的一顆球（追蹤編號 "+trackId+"）";
            if(hidden!=null){previous=ball;return hidden;}
        }
        if(phase!=Phase.WAIT_RISE&&t-releaseTime>cfg.maxFlightSeconds){reason="出手後 "+cfg.maxFlightSeconds+" 秒內沒有落到框下，重來";restart();}
        float eps=.05f*w;
        float rimLine=ShotDebug.entryLine(hoop);
        boolean rising=previous!=null&&ball.y()<previous.y()-eps;
        boolean falling=previous!=null&&ball.y()>=previous.y()-eps;

        // 1.12：從投籃者背後拍、或很遠時，球出手後被身體擋住，第一次看到時已經在籃框上方。
        // 這顆球（新的追蹤編號）的第一個點就在框上方附近 → 當作已出手，仍要框上 N 幀、再落到框口／框下才算。
        boolean first=firstPoint;firstPoint=false;
        if(phase==Phase.WAIT_RISE&&first&&cfg.allowLatePickup&&ball.y()<rimLine-.3f*w
            &&Math.abs(ball.x()-hoop.x())<=(cfg.aboveZoneHalfWidthRims+2)*w){
            phase=Phase.RISEN;releaseTime=t;releaseX=ball.x();releaseY=ball.y();aboveRun=0;handOk=distanceOk=true;
            reason="球出現時已在籃框上方（出手被擋住）";
        }
        // 1. 上升
        if(phase==Phase.WAIT_RISE){
            if(rising){if(riseRun==0)riseStart=previous;riseRun++;}
            else{riseRun=0;riseStart=null;}
            if(riseStart!=null&&riseRun>=need(cfg.minRiseFrames)&&riseStart.y()-ball.y()>=cfg.minRiseRims*w){
                phase=Phase.RISEN;releaseTime=riseStart.t();releaseX=riseStart.x();releaseY=riseStart.y();aboveRun=0;
                handOk=handSeparated(ball,arm);distanceOk=shooterFar(hoop,arm);
                reason="已確認上升 "+String.format(Locale.US,"%.1f",(riseStart.y()-ball.y())/w)+" 框寬";
            }else if(riseRun>0)reason="上升中 "+riseRun+"/"+need(cfg.minRiseFrames);
        }
        // 2. 超過籃框高度（上升那幾幀若已在框上也算）
        if(phase==Phase.RISEN){
            boolean above=ball.y()<rimLine&&Math.abs(ball.x()-hoop.x())<=cfg.aboveZoneHalfWidthRims*w;
            aboveRun=above?aboveRun+1:0;
            if(!handOk||!distanceOk){reason=!handOk?"出手時球未離手（可選條件）":"球員離籃框太近（可選條件）";restart();}
            else if(aboveRun>=need(cfg.minAboveFrames)){phase=Phase.ABOVE_DONE;belowRun=0;reason="框上方連續 "+aboveRun+" 幀";}
            else if(!above&&previous!=null&&ball.y()>previous.y()+eps&&ball.y()>rimLine){
                // 沒到框上就往下掉（運球、傳球、搶籃板後抬手）：重新等上升
                reason="沒超過籃框高度就下降";restart();
            }
        }
        // 3. 往下進入框下判定區
        else if(phase==Phase.ABOVE_DONE){
            boolean below=ball.y()>hoop.y2()&&ball.y()<=hoop.y2()+cfg.belowZoneDepthRims*w
                &&Math.abs(ball.x()-hoop.x())<=cfg.belowZoneHalfWidthRims*w;
            belowRun=below&&falling?belowRun+1:below?belowRun:0;
            // 「落到籃框高度」：從後方拍時球停在框口時，球心在畫面上常略高於框頂，所以從框頂上方 0.75 框寬起算
            if(falling&&ball.y()>=hoop.y1()-.75f*w&&ball.y()<=hoop.y2()+.5f*w&&Math.abs(ball.x()-hoop.x())<=cfg.rimArrivalHalfWidthRims*w)arrivedAtRim=true;
            if(belowRun>=need(cfg.minBelowFrames)){previous=ball;return confirm(t,"框上→框下完整拋物線");}
            reason="等待落到框下 "+belowRun+"/"+need(cfg.minBelowFrames);
        }
        previous=ball;
        return null;
    }

    /** 已完成上升＋框上、而且往下落到籃框高度（框中心附近），之後才不見：多半是進網或被籃板擋住。 */
    private boolean occludedAtRim(double t){return cfg.rimArrivalCountsAsBelow&&phase==Phase.ABOVE_DONE&&arrivedAtRim&&t-releaseTime<=cfg.maxFlightSeconds+cfg.maxGapSeconds;}

    private Confirmed confirm(double t,String how){
        Confirmed out=null;
        if(t-lastConfirm>=cfg.minShotIntervalSeconds){out=new Confirmed(releaseTime,t,releaseX,releaseY,how);lastConfirm=t;reason="確認出手："+how;}
        else reason="距離上一球太近，不重複計算";
        Point keep=previous;int keepTrack=track;restart();previous=keep;track=keepTrack;
        return out;
    }

    private boolean handSeparated(Point ball,Arm arm){
        if(!cfg.requireHandSeparation||arm==null||!arm.valid())return true; // 沒骨架時不擋
        double forearm=Math.hypot(arm.wrist().x()-arm.elbow().x(),arm.wrist().y()-arm.elbow().y());
        return Math.hypot(ball.x()-arm.wrist().x(),ball.y()-arm.wrist().y())>=cfg.handSeparationForearms*forearm;
    }
    private boolean shooterFar(Detection hoop,Arm arm){
        if(!cfg.requireShooterDistance||arm==null||arm.shoulder().confidence()<.5f)return true;
        return Math.abs(arm.shoulder().x()-hoop.x())>=cfg.minShooterDistanceRims*hoop.width();
    }
}
