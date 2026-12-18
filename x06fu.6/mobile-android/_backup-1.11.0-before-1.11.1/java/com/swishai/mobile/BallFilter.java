package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.Detection;

/**
 * 1.9 問題 2：在判斷引擎看到偵測結果之前，先移除「不是球的球」。
 *   (a) 手動遮罩：畫面比例座標的矩形（例如籃板上的紅色瞄準框），裡面的球偵測一律忽略。
 *   (b) 自動籃板遮罩（可選）：籃框正上方一塊，跟著籃框位置走。
 *   (c) 靜止過濾：同一位置連續 staticFrames 次、跨越 staticMinSeconds 秒都幾乎不動的「球」，
 *       之後在那個位置的球偵測都忽略，直到 staticForgetSeconds 秒沒再出現。
 * 只處理類別 0（籃球）與 1（框內球）；球員與籃框不受影響。
 */
public final class BallFilter {
    private final DetectionConfig cfg;
    /** 一個疑似靜止的位置。anchor 固定在第一次看到的位置，慢慢移動的真球不會被一路拖著判成靜止。 */
    private static final class Spot { float x,y,r; double first,last; int hits; boolean fake; }
    private final List<Spot> spots=new ArrayList<>();
    public int maskedLastFrame,staticLastFrame;
    public BallFilter(DetectionConfig cfg){this.cfg=cfg;}

    public void reset(){spots.clear();maskedLastFrame=staticLastFrame=0;}

    /** 已確認為假球的位置（給畫面除錯疊圖用）。 */
    public List<float[]> fakeSpots(){List<float[]> out=new ArrayList<>();for(Spot s:spots)if(s.fake)out.add(new float[]{s.x,s.y,s.r});return out;}

    public List<Detection> apply(List<Detection> detections,double t,int width,int height,Detection hoop){
        maskedLastFrame=staticLastFrame=0;
        boolean useStatic=cfg.staticFrames>0;
        if(cfg.masks().isEmpty()&&!(cfg.autoBackboardMask&&hoop!=null)&&!useStatic)return detections;
        // 過期：一般候選位置中斷 0.6 秒就重算（要「連續」）；已判定假球的位置久一點才解除。
        spots.removeIf(s->t-s.last>(s.fake?cfg.staticForgetSeconds:Math.max(.6,cfg.maxGapSeconds)));
        List<Detection> kept=new ArrayList<>(detections.size());
        List<Spot> touched=new ArrayList<>();
        for(Detection d:detections){
            if(d.cls()!=0&&d.cls()!=1){kept.add(d);continue;}
            if(masked(d,width,height,hoop)){maskedLastFrame++;continue;}
            if(d.cls()==0&&useStatic&&d.confidence()>=.05f){
                Spot spot=observe(d,t,touched);
                if(spot!=null&&spot.fake){staticLastFrame++;continue;}
            }
            kept.add(d);
        }
        return kept.size()==detections.size()?detections:List.copyOf(kept);
    }

    boolean masked(Detection d,int width,int height,Detection hoop){
        float nx=d.x()/Math.max(1,width),ny=d.y()/Math.max(1,height);
        for(DetectionConfig.Rect r:cfg.masks())if(r.contains(nx,ny))return true;
        if(cfg.autoBackboardMask&&hoop!=null){
            float w=hoop.width();
            return Math.abs(d.x()-hoop.x())<=cfg.autoMaskHalfWidthRims*w&&d.y()<=hoop.y1()&&d.y()>=hoop.y1()-cfg.autoMaskHeightRims*w;
        }
        return false;
    }

    private Spot observe(Detection d,double t,List<Spot> touched){
        float r=Math.max(cfg.staticMinPx,cfg.staticRadiusBallWidths*Math.max(d.width(),d.height()));
        Spot best=null;float bestDistance=Float.MAX_VALUE;
        for(Spot s:spots){
            float distance=(float)Math.hypot(d.x()-s.x,d.y()-s.y);
            if(distance<=Math.max(r,s.r)&&distance<bestDistance){best=s;bestDistance=distance;}
        }
        if(best==null){
            best=new Spot();best.x=d.x();best.y=d.y();best.r=r;best.first=best.last=t;best.hits=1;spots.add(best);
            if(spots.size()>64)spots.remove(0);
        }else if(!touched.contains(best)){ // 同一幀同一位置的重複框只算一次
            best.hits++;best.last=t;
            if(!best.fake&&best.hits>=cfg.staticFrames&&t-best.first>=cfg.staticMinSeconds)best.fake=true;
        }
        touched.add(best);
        return best;
    }
}
