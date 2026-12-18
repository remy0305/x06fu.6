package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.Detection;

/**
 * 1.9 問題 1：兩段式偵測（類似 SAHI 切片，但只切籃框附近一塊）。
 *   第一段：高解析度相機畫面縮到 trackingLongSide（預設 640）整張偵測，追蹤球和人；判斷引擎都在這個座標系。
 *   第二段：從「未縮小的」高解析度原圖裁籃框附近一個正方形 ROI 另外偵測。籃框在模型輸入中變大好幾倍，
 *          小籃框、框邊的球、進網的球都更容易抓到。結果換算回追蹤座標後與第一段合併。
 * 這裡只有幾何與合併（純 Java，可單元測試）；實際推論在 MainActivity / 回放程式。
 */
public final class TwoStage {
    private TwoStage(){}

    /**
     * 第二段 ROI，回傳高解析度原圖座標。
     * @param hoop 追蹤座標系中的籃框
     * @param scale 高解析度 ÷ 追蹤座標（例如 1280/640 = 2）
     */
    public static HoopFocus.Region roi(Detection hoop,float scale,int hiW,int hiH,DetectionConfig cfg){
        if(hoop==null||hoop.width()<2)return null;
        float rim=hoop.width()*scale;
        int side=(int)Math.ceil(Math.max(cfg.roiMinSide,cfg.roiRimWidths*rim));
        side=Math.min(side,Math.min(hiW,hiH));
        float cx=hoop.x()*scale,cy=hoop.y()*scale-cfg.roiShiftUpRimWidths*rim;
        int left=Math.max(0,Math.min(hiW-side,Math.round(cx-side/2f)));
        int top=Math.max(0,Math.min(hiH-side,Math.round(cy-side/2f)));
        return new HoopFocus.Region(left,top,left+side,top+side);
    }

    /** 一次模型推論：hires=true 從高解析度原圖裁；region=null 表示整張。 */
    public record Pass(boolean hires,HoopFocus.Region region,boolean roi) {}
    /** 合併後交給判斷引擎的結果（全部在追蹤座標）。 */
    public record Combined(List<Detection> detections,HoopFocus.Region focus,boolean fullView) {}

    /**
     * 每一幀要跑哪幾次推論。App（MainActivity）與電腦回放（tools/replay/ReplayStrict）共用，保證兩邊行為一致。
     * - 關閉兩段式或沒有高解析度影像：完全沿用 1.8 的 HoopFocus（每幀一次）。
     * - 還沒找到籃框：每 3 幀一次整張，其餘從高解析度原圖輪流切方塊找籃框（同樣每幀一次）。
     * - 已鎖定籃框：整張（追蹤球和人）＋每 roiEveryNFrames 幀一次高解析度籃框 ROI。
     */
    public static List<Pass> plan(DetectionConfig cfg,Detection hoop,List<AnalysisEngine.Point> trail,double t,int w,int h,int hiW,int hiH,int frame){
        return plan(cfg,hoop,null,null,trail,t,w,h,hiW,hiH,frame);
    }
    /**
     * 1.11 找籃框（手機放遠、籃框很小時）：
     *   有候選（看到一次但還沒確認）→ 盯著那一塊用高解析度連看幾幀，讓它被確認；
     *   曾經找到、剛跟丟 → 回原位置找；
     *   都沒有 → 從高解析度原圖切 searchTileSide 的方塊，一塊一塊掃（每 3 幀插一次整張）。
     */
    public static List<Pass> plan(DetectionConfig cfg,Detection hoop,Detection candidate,Detection lastHoop,List<AnalysisEngine.Point> trail,double t,int w,int h,int hiW,int hiH,int frame){
        return plan(cfg,hoop,candidate,lastHoop,null,trail,t,w,h,hiW,hiH,frame);
    }
    public static List<Pass> plan(DetectionConfig cfg,Detection hoop,Detection candidate,Detection lastHoop,Detection ballTarget,List<AnalysisEngine.Point> trail,double t,int w,int h,int hiW,int hiH,int frame){
        if(!cfg.twoStage||hiW<=w)return List.of(new Pass(false,HoopFocus.chooseLive(hoop,trail,t,w,h,frame),false));
        if(hoop==null){
            if(frame%3==0)return List.of(new Pass(false,null,false));
            Detection focus=candidate!=null?candidate:lastHoop;
            if(focus!=null)return List.of(new Pass(true,roi(focus,(float)hiW/w,hiW,hiH,cfg),false));
            return List.of(new Pass(true,tile(hiW,hiH,cfg.searchTileSide,frame-frame/3-1),false));
        }
        float scale=(float)hiW/w;
        HoopFocus.Region rimRoi=roi(hoop,scale,hiW,hiH,cfg);
        if(frame%Math.max(1,cfg.roiEveryNFrames)!=0)return List.of(new Pass(false,null,false));
        if(cfg.ballFocus&&ballTarget!=null&&frame%2==1){
            HoopFocus.Region ballRoi=square(ballTarget,scale,hiW,hiH,Math.max(cfg.ballRoiMinSide,cfg.ballRoiRimWidths*hoop.width()*scale));
            float cx=(ballRoi.left()+ballRoi.right())/2f,cy=(ballRoi.top()+ballRoi.bottom())/2f;
            boolean insideRim=cx>=rimRoi.left()&&cx<=rimRoi.right()&&cy>=rimRoi.top()&&cy<=rimRoi.bottom();
            if(!insideRim)return List.of(new Pass(true,ballRoi,true),new Pass(true,rimRoi,true));
        }
        return List.of(new Pass(false,null,false),new Pass(true,rimRoi,true));
    }
    /** 1.12 跟球目標（追蹤座標的框）：有近期軌跡就預測下一個位置；沒有就取投籃者上半身＋頭上方。 */
    public static Detection ballTarget(List<AnalysisEngine.Point> trail,Detection shooter,double t){
        if(trail!=null&&!trail.isEmpty()){
            AnalysisEngine.Point p=trail.get(trail.size()-1);
            if(t-p.t()<=.5){
                float x=p.x(),y=p.y();
                if(trail.size()>=2){AnalysisEngine.Point q=trail.get(trail.size()-2);double dt=p.t()-q.t();
                    if(dt>0&&dt<=.5){double k=Math.min(1,(t-p.t())/dt);x+=(float)((p.x()-q.x())*k);y+=(float)((p.y()-q.y())*k);}}
                return new Detection(0,1,x-1,y-1,x+1,y+1);
            }
        }
        if(shooter==null)return null;
        float h=shooter.height();
        return new Detection(0,1,shooter.x1()-.3f*h,shooter.y1()-.7f*h,shooter.x2()+.3f*h,shooter.y1()+.5f*h);
    }
    /** 以 target 中心、邊長至少 side（原圖像素）且能包住 target 的正方形。 */
    static HoopFocus.Region square(Detection target,float scale,int hiW,int hiH,float side){
        int s=(int)Math.ceil(Math.max(side,Math.max(target.width(),target.height())*scale));
        s=Math.min(s,Math.min(hiW,hiH));
        float cx=target.x()*scale,cy=target.y()*scale;
        int left=Math.max(0,Math.min(hiW-s,Math.round(cx-s/2f))),top=Math.max(0,Math.min(hiH-s,Math.round(cy-s/2f)));
        return new HoopFocus.Region(left,top,left+s,top+s);
    }

    /** @param results 每次推論的偵測，座標已還原到該次輸入影像（追蹤圖或高解析度原圖）上 */
    public static Combined combine(List<Pass> passes,List<List<Detection>> results,float scale,DetectionConfig cfg,boolean searchingHoop){
        List<Detection> full=null;HoopFocus.Region focus=null;boolean fullView=false;
        List<List<Detection>> rois=new ArrayList<>();List<HoopFocus.Region> roiRegions=new ArrayList<>();
        for(int i=0;i<passes.size();i++){
            Pass p=passes.get(i);List<Detection> r=p.hires()?toTracking(results.get(i),scale):results.get(i);
            HoopFocus.Region tracked=p.region()==null?null:p.hires()?toTracking(p.region(),scale):p.region();
            if(p.roi()){rois.add(r);roiRegions.add(tracked);focus=tracked;}
            else{full=r;if(tracked==null)fullView=true;else focus=tracked;}
        }
        if(full==null)full=List.of();
        if(searchingHoop)fullView=true; // 與 1.8 相同：找籃框階段的切片結果可以建立籃框
        List<Detection> merged=full;
        for(int i=0;i<rois.size();i++)merged=merge(merged,rois.get(i),roiRegions.get(i),cfg.roiMergeIou);
        return new Combined(merged,focus,fullView);
    }

    /** 重疊 25% 的方塊，由上往下、由左往右輪流（籃框通常在畫面上半部，上排先掃）。 */
    static HoopFocus.Region tile(int w,int h,int side,int index){
        side=Math.max(160,Math.min(side,Math.min(w,h)));
        int cols=w<=side?1:(int)Math.ceil((w-side)/(.75*side))+1,rows=h<=side?1:(int)Math.ceil((h-side)/(.75*side))+1;
        int k=Math.floorMod(index,cols*rows),r=k/cols,c=k%cols;
        int left=cols==1?0:(int)Math.round(c*(w-side)/(cols-1.0)),top=rows==1?0:(int)Math.round(r*(h-side)/(rows-1.0));
        return new HoopFocus.Region(left,top,left+side,top+side);
    }
    /** 高解析度座標的偵測 → 追蹤座標。 */
    public static List<Detection> toTracking(List<Detection> hi,float scale){
        List<Detection> out=new ArrayList<>(hi.size());
        for(Detection d:hi)out.add(new Detection(d.cls(),d.confidence(),d.x1()/scale,d.y1()/scale,d.x2()/scale,d.y2()/scale));
        return out;
    }

    /** 高解析度 ROI → 追蹤座標的 Region（給疊圖與紀錄用）。 */
    public static HoopFocus.Region toTracking(HoopFocus.Region r,float scale){
        return new HoopFocus.Region((int)Math.floor(r.left()/scale),(int)Math.floor(r.top()/scale),(int)Math.ceil(r.right()/scale),(int)Math.ceil(r.bottom()/scale));
    }

    /**
     * 合併：ROI 的解析度高，同類別且重疊（IoU ≥ mergeIou）時以 ROI 結果為準，全畫面那個丟掉；
     * 其餘全畫面偵測保留（ROI 外的球、球員，或 ROI 漏抓的球）。
     * ROI 邊緣被切到一半的框（貼著裁切邊）不可靠，若全畫面也有同物件則保留全畫面的。
     */
    public static List<Detection> merge(List<Detection> full,List<Detection> roi,HoopFocus.Region roiTracking,float mergeIou){
        List<Detection> roiKept=new ArrayList<>();
        for(Detection r:roi){
            boolean clipped=roiTracking!=null&&(r.x1()<=roiTracking.left()+1||r.y1()<=roiTracking.top()+1||r.x2()>=roiTracking.right()-1||r.y2()>=roiTracking.bottom()-1);
            if(clipped){boolean fullHas=false;for(Detection f:full)if(f.cls()==r.cls()&&YoloDecoder.iou(f,r)>=mergeIou){fullHas=true;break;}if(fullHas)continue;}
            roiKept.add(r);
        }
        List<Detection> out=new ArrayList<>(roiKept);
        for(Detection f:full){
            boolean replaced=false;
            for(Detection r:roiKept)if(r.cls()==f.cls()&&YoloDecoder.iou(f,r)>=mergeIou){replaced=true;break;}
            if(!replaced)out.add(f);
        }
        out.sort(Comparator.comparingDouble(d->-d.confidence()));
        return List.copyOf(out);
    }
}
