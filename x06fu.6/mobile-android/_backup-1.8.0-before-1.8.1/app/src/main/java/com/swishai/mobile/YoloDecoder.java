package com.swishai.mobile;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.Detection;
public final class YoloDecoder {
    public static List<Detection> decode(float[][] output,int width,int height,int size){
        if(output.length!=9)throw new IllegalArgumentException("Expected 4 coordinates + 5 classes, got "+output.length);
        float scale=Math.min((float)size/width,(float)size/height);
        int left=(size-Math.round(width*scale))/2,top=(size-Math.round(height*scale))/2;
        List<Detection> raw=new ArrayList<>();
        for(int i=0;i<output[0].length;i++){
            int cls=0;float conf=output[4][i];for(int c=1;c<5;c++)if(output[4+c][i]>conf){cls=c;conf=output[4+c][i];}
            if(conf<.05f)continue;
            float cx=output[0][i],cy=output[1][i],w=output[2][i],h=output[3][i];
            if(!Float.isFinite(cx+cy+w+h+conf)||w<=0||h<=0)continue;
            raw.add(new Detection(cls,conf,clip((cx-w/2-left)/scale,width),clip((cy-h/2-top)/scale,height),clip((cx+w/2-left)/scale,width),clip((cy+h/2-top)/scale,height)));
        }
        raw.sort(Comparator.comparingDouble(d->-d.confidence()));List<Detection> kept=new ArrayList<>();
        for(Detection d:raw){boolean duplicate=false;for(Detection k:kept)if(d.cls()==k.cls()&&iou(d,k)>.7){duplicate=true;break;}if(!duplicate)kept.add(d);if(kept.size()>=300)break;}
        return kept;
    }
    private static float clip(float v,int max){return Math.max(0,Math.min(max,v));}
    public static float iou(Detection a,Detection b){float overlap=Math.max(0,Math.min(a.x2(),b.x2())-Math.max(a.x1(),b.x1()))*Math.max(0,Math.min(a.y2(),b.y2())-Math.max(a.y1(),b.y1()));return overlap/Math.max(1,a.width()*a.height()+b.width()*b.height()-overlap);}
}
