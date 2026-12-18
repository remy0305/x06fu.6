package com.swishai.mobile;

import java.util.List;
import com.swishai.mobile.AnalysisEngine.*;

/** One YOLO pass per frame: magnify a recent approaching ball, periodically reacquire full view. */
public final class HoopFocus {
    /** Reacquire a small occluded rim-area ball; still run a full scan every third frame. */
    public static Region chooseLive(Detection hoop,List<Point> trail,double t,int w,int h,int frame){
        if(hoop==null){
            if(frame%3==0)return null;
            return searchTile(w,h,frame-frame/3-1);
        }
        Region approaching=choose(hoop,trail,t,w,h,frame);
        if(approaching!=null){
            Point ball=trail.get(trail.size()-1);
            boolean early=trail.size()==1;
            Point before=early?null:trail.get(trail.size()-2);
            boolean rising=before!=null&&ball.t()>before.t()&&ball.t()-before.t()<=.45&&ball.y()<before.y();
            if((early||rising)&&Math.abs(ball.x()-hoop.x())<=1.5*hoop.width()){
                // A tight crop cut off the top of a real weak ball at y=89 in the phone log.
                // Leave room for a near-vertical ascent before a second point establishes velocity.
                double top=Math.min(approaching.top(),hoop.y1()-2.5*hoop.height());
                if(rising){double vy=(ball.y()-before.y())/(ball.t()-before.t());
                    top=Math.min(top,ball.y()+Math.max(-3*hoop.height(),vy*.25)-Math.max(24,.7*hoop.height()));}
                int expandedTop=Math.max(0,(int)Math.floor(top));
                if(approaching.width()*(approaching.bottom()-expandedTop)>.65*w*h)return null;
                return new Region(approaching.left(),expandedTop,approaching.right(),approaching.bottom());
            }
            return approaching;
        }
        if(frame%3==0||hoop==null||hoop.width()<10||hoop.height()<10)return null;
        if(!trail.isEmpty()){
            Point ball=trail.get(trail.size()-1);
            if(t-ball.t()<=.45&&Math.abs(ball.x()-hoop.x())>3*hoop.width())return null;
        }
        int size=(int)Math.ceil(Math.max(256,4*Math.max(hoop.width(),hoop.height())));
        int left=Math.max(0,Math.min(w-size,(int)(hoop.x()-size/2f)));
        int top=Math.max(0,Math.min(h-size,(int)(hoop.y()-size/2f)));
        int right=Math.min(w,left+size),bottom=Math.min(h,top+size);
        if((right-left)*(bottom-top)>.65*w*h)return null;
        return new Region(left,top,right,bottom);
    }
    /**
     * A distant rim is ~20 px wide in a 640 px frame: the full view and the former 65% halves
     * score it 0.02-0.04, while a ~256 px tile around it scores 0.64 (2026-12-06 replay probe).
     * Cycle overlapping square tiles, top rows first, still one model call per frame.
     */
    static Region searchTile(int w,int h,int index){
        int side=Math.min(Math.min(w,h),Math.max(224,(int)Math.ceil(.4*Math.max(w,h))));
        int cols=w<=side?1:(int)Math.ceil((w-side)/(.75*side))+1,rows=h<=side?1:(int)Math.ceil((h-side)/(.75*side))+1;
        int tile=Math.floorMod(index,cols*rows),r=tile/cols,c=tile%cols;
        int left=cols==1?0:(int)Math.round(c*(w-side)/(cols-1.0)),top=rows==1?0:(int)Math.round(r*(h-side)/(rows-1.0));
        return new Region(left,top,left+side,top+side);
    }
    public record Region(int left,int top,int right,int bottom) {
        public int width(){return right-left;} public int height(){return bottom-top;}
        public Detection restore(Detection d){return new Detection(d.cls(),d.confidence(),d.x1()+left,d.y1()+top,d.x2()+left,d.y2()+top);}
    }
    public static Region choose(Detection hoop,List<Point> trail,double t,int w,int h,int frame){
        if(frame%3==0||hoop==null||trail.isEmpty()||hoop.width()<10||hoop.height()<10)return null;
        Point ball=trail.get(trail.size()-1);
        if(t-ball.t()<0||t-ball.t()>.45||Math.abs(ball.x()-hoop.x())>3*hoop.width()
            ||ball.y()<hoop.y1()-4*hoop.height()||ball.y()>hoop.y2()+hoop.height())return null;
        float px=Math.max(24,hoop.width()),py=Math.max(24,.7f*hoop.height());
        float x1=Math.min(ball.x(),hoop.x1())-px,x2=Math.max(ball.x(),hoop.x2())+px;
        float y1=Math.min(ball.y(),hoop.y1())-py,y2=Math.max(ball.y(),hoop.y2())+py;
        float cx=(x1+x2)/2,cy=(y1+y2)/2;
        float rw=Math.max(160,x2-x1),rh=Math.max(160,y2-y1);
        int left=Math.max(0,(int)Math.floor(cx-rw/2)),top=Math.max(0,(int)Math.floor(cy-rh/2));
        int right=Math.min(w,(int)Math.ceil(cx+rw/2)),bottom=Math.min(h,(int)Math.ceil(cy+rh/2));
        if(right<=left||bottom<=top||(right-left)*(bottom-top)>.65*w*h)return null;
        return new Region(left,top,right,bottom);
    }
}
