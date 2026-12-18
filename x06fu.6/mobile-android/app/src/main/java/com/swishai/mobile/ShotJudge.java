package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/**
 * Shot / make counting ported from basketball-shot-analysis-main (src/run.py), which the user found
 * reliable. It follows states that last many frames instead of catching one crossing frame:
 *   HOLD   ball raised above the shoulder and close to a hand          (run.py release_start + ball_near_body)
 *   FLIGHT ball has left the hand: one shot                             (release_end)
 *          made at once if the ball is seen under the rim, centred      (ball_under_basket, 100 px)
 *          otherwise judged when the ball starts moving away from the rim (distances[-1] > distances[-2], 70 px)
 *   RESET  ball back near the body                                       (ball_near_body, 50 px)
 * run.py used fixed pixels for one video; here every distance is relative to the shooter's torso
 * (shoulder to hip) or to the rim width, so it holds for any phone, resolution or distance.
 */
public final class ShotJudge {
    public enum State { IDLE, HOLD, FLIGHT, JUDGED }
    public static final String MADE="確認進球",MISSED="確認未進",UNSURE="無法判定";
    public static final class Shot { public final int id; public final double time; public String outcome=UNSURE; boolean late; Shot(int id,double time){this.id=id;this.time=time;} }

    private static final int NOSE=0,L_SH=11,R_SH=12,L_WR=15,R_WR=16,L_HIP=23,R_HIP=24;
    public final List<Shot> shots=new ArrayList<>();
    public State state=State.IDLE;
    public String debug="";
    public int made;
    private double holdStart,flightStart,judgedAt;
    private boolean seenAbove,inNet,tentative,nearCentred;private double nearTime=-1,prevT=-100;private float prevX,prevY;private double prevShot=-100;
    private double lastDistance=-1;private int recede;
    private float lastTorso=-1;
    private double lastNearHand=-100,lastHandsUp=-100,lastShot=-100;

    public void reset(){shots.clear();hybrid=false;engineShots=engineMade=0;engineMakes.clear();flight=null;seen.clear();lockedRim=null;otherRimSince=-1;tentative=false;inNet=false;prevShot=-100;made=0;state=State.IDLE;lastDistance=-1;recede=0;seenAbove=false;lastTorso=-1;lastNearHand=lastHandsUp=lastShot=-100;}

    /** Camera rebound or restart: drop the shot in progress, keep the counted shots. */
    public void clearTemporal(){state=State.IDLE;nearCentred=false;tentative=false;inNet=false;seenAbove=false;lastDistance=-1;recede=0;lastNearHand=lastHandsUp=-100;}

    /** ball, rim and pose may each be null when not seen in this frame. Coordinates in frame pixels. */
    public void update(double t,Detection ball,Detection rim,List<Joint> pose){
        if(ball!=null&&isStatic(t,ball))ball=null;
        rim=steadyRim(t,rim);
        Body body=Body.of(pose);if(body!=null)lastTorso=body.torso;
        debug=body==null?"nobody":String.format(Locale.US,"sh=%.0f hip=%.0f torso=%.0f hand=%s",body.shoulderY,body.hipY,body.torso,ball==null?"-":String.format(Locale.US,"%.2f",body.handDistance(ball)/body.torso));
        if(body!=null){
            if(ball!=null&&body.handDistance(ball)<.9f*body.torso)lastNearHand=t;
            if(body.handsUp())lastHandsUp=t;
        }
        switch(state){
            case IDLE->{
                if(ball!=null&&body!=null&&ball.y2()<body.shoulderY&&body.handDistance(ball)<.9f*body.torso){state=State.HOLD;holdStart=t;}
                // The ball is often hidden by hands and head while it is raised (seen in replay at 8 FPS):
                // it reappears already flying. Count it when it was in the hands, or the hands were up, just before.
                else if(ball!=null&&body!=null&&ball.y()<body.shoulderY&&body.handDistance(ball)>1.1f*body.torso&&(rim==null||Math.hypot(ball.x()-rim.x(),ball.y()-rim.y())>3*rim.width()) // not a rebound off the rim
                    &&(t-lastNearHand<=1.6||t-lastHandsUp<=.6)&&t-lastShot>=1.2)startFlight(t);
            }
            case HOLD->{
                if(t-holdStart>3){state=State.IDLE;return;} // held too long: not a shot (passing, posing)
                if(ball==null)return;
                if(body!=null&&ball.y()>body.hipY){state=State.IDLE;return;} // dropped to dribble
                float torso=body!=null?body.torso:lastTorso;
                boolean left=body!=null?body.handDistance(ball)>1.1f*torso:torso>0&&rim!=null&&ball.y()<rim.y2(); // no pose: ball is up near the rim
                if(left&&t-lastShot>=1.2)startFlight(t);else if(left)state=State.IDLE;
            }
            case FLIGHT->{
                // A start is only a candidate until the ball comes near the rim: dribbles, passes and
                // rebounds that never approach the rim are dropped instead of counted (was a double count).
                if(tentative&&t-flightStart>2.0){state=State.IDLE;lastShot=prevShot;return;}
                if(t-flightStart>3.5){if(inNet)judge(true,t);else{state=State.JUDGED;judgedAt=t;}return;} // stays 無法判定
                // Far cameras (rim ~15 px): the ball often vanishes in the net and is never seen below the rim.
                // Last seen at the rim, centred or heading to its centre, and not seen again for 0.8 s: it went in.
                if(!tentative&&nearCentred&&t-nearTime>=.8&&(ball==null||rim==null||Math.hypot(ball.x()-rim.x(),ball.y()-rim.y())>=3*rim.width())){judge(true,t);return;} // really gone from the rim (Codex review #6)
                if(ball==null||rim==null)return;
                float dx=Math.abs(ball.x()-rim.x()),w=rim.width();
                double d=Math.hypot(ball.x()-rim.x(),ball.y()-rim.y());
                if(tentative){if(d>4*w)return;tentative=false;if(hybrid)flight=new Flight(flightStart);else shots.add(new Shot(shots.size()+1,flightStart));}
                if(d<3*w){
                    boolean centred=dx<.5f*w&&ball.y()-rim.y()>-1.2f*w;
                    if(!centred&&t-prevT<=.3&&seenAbove){ // heading for the centre: one frame ahead on the same line
                        double k=.125/(t-prevT);float px=ball.x()+(float)((ball.x()-prevX)*k),py=ball.y()+(float)((ball.y()-prevY)*k);
                        centred=ball.y()>prevY&&Math.abs(px-rim.x())<.5f*w&&Math.abs(py-rim.y())<.8f*w;
                    }
                    nearCentred=centred&&(seenAbove||ball.y()<rim.y());nearTime=t;
                }else nearCentred=false;
                prevT=t;prevX=ball.x();prevY=ball.y();
                if(ball.y()<rim.y())seenAbove=true;
                // Ball centred in the lower half of the hoop box (the net) after being above: it went in,
                // even if it is hidden afterwards and reappears far away (seen in replay: makes missed).
                else if(seenAbove&&dx<.35f*w)inNet=true;
                if(seenAbove&&ball.y()>rim.y2()&&dx<.45f*w){judge(true,t);return;}
                if(lastDistance>=0&&d>lastDistance&&d>.5*w){recede++;}else recede=0;
                lastDistance=d;
                // Judge a miss only once the ball has left the rim area; a ball bouncing straight up off the rim
                // can still drop in (seen in replay: judged a miss on the way up).
                boolean away=dx>1.0f*w||d>3*w||ball.y()>rim.y2()&&dx>.45f*w;
                if(recede>=1&&seenAbove&&(away||inNet)){judge(inNet||ball.y()>rim.y()&&dx<.6f*w,t);}
            }
            case JUDGED->{
                boolean caught=ball!=null&&body!=null&&body.handDistance(ball)<.45f*body.torso;
                if(caught||t-judgedAt>.6)state=State.IDLE;
            }
        }
    }
    // A false "ball" that never moves (a mark on the backboard, a bag): seen again and again at the same pixel.
    private final ArrayDeque<float[]> seen=new ArrayDeque<>();
    private boolean isStatic(double t,Detection ball){
        while(!seen.isEmpty()&&t-seen.peekFirst()[0]>6)seen.removeFirst();
        int hits=0;double first=t;
        for(float[] s:seen)if(Math.abs(s[1]-ball.x())<=2.5f&&Math.abs(s[2]-ball.y())<=2.5f){hits++;first=Math.min(first,s[0]);}
        seen.addLast(new float[]{(float)t,ball.x(),ball.y()});
        return hits>=2&&t-first>=1.0;
    }
    // The hoop does not move: a sudden different box (another object taken for the rim) is ignored
    // unless it stays for 8 s (the phone really was moved).
    private Detection lockedRim;private double otherRimSince=-1;
    private Detection steadyRim(double t,Detection rim){
        if(rim==null)return lockedRim;
        boolean same=lockedRim!=null&&Math.abs(rim.x()-lockedRim.x())<.6f*lockedRim.width()&&Math.abs(rim.y()-lockedRim.y())<.6f*lockedRim.width()
            &&rim.width()>.7f*lockedRim.width()&&rim.width()<1.4f*lockedRim.width();
        if(lockedRim==null||same){lockedRim=rim;otherRimSince=-1;return rim;}
        if(otherRimSince<0)otherRimSince=t;
        if(t-otherRimSince>=8){lockedRim=rim;otherRimSince=-1;return rim;}
        return lockedRim;
    }
    /**
     * 1.9 嚴格模式：引擎的 ShotGate 已看到「上升＋框上 N 幀」（出手要等落到框下才正式確認）。
     * 先讓判官從現在開始跟這顆球到籃框，等引擎確認出手時，這球的進／沒進就由判官自己看到的球路決定。
     * 只開「暫定」飛行：判官不會因此多算一球（hybrid 模式的出手數仍只來自引擎）。
     */
    public void follow(double t){
        if(state==State.IDLE||state==State.JUDGED&&t-judgedAt>.3||state==State.HOLD)startFlight(t);
    }
    private void startFlight(double t){tentative=true;nearCentred=false;nearTime=-1;prevT=-100;state=State.FLIGHT;flightStart=t;prevShot=lastShot;lastShot=t;lastDistance=-1;recede=0;seenAbove=false;inNet=false;}
    private void judge(boolean isMade,double t){
        state=State.JUDGED;judgedAt=t;String outcome=isMade?MADE:MISSED;
        if(!hybrid){Shot shot=shots.get(shots.size()-1);shot.outcome=outcome;if(isMade)made++;return;}
        if(flight!=null){flight.outcome=outcome;if(flight.shot!=null)flight.shot.outcome=outcome;recount();}
    }

    // Hybrid: the engine's shot detector counts the shots (it needs no pose and found 96% of shots in replay
    // when the rim is big enough); this judge decides made or missed for each of them from the flight to the rim.
    private boolean hybrid;private int engineShots,engineMade;
    private final List<Double> engineMakes=new ArrayList<>();
    private static final class Flight{final double start;String outcome=UNSURE;Shot shot;Flight(double s){start=s;}}
    private Flight flight;
    public void engine(double t,int shotCount,int madeCount,double lastShotTime){engine(t,shotCount,madeCount,lastShotTime,null);}
    /**
     * 1.9：嚴格模式下引擎要等球落到框下才確認出手，送來的時候球多半已經過了籃框，這裡的飛行追蹤來不及判。
     * engineOutcomes（與引擎出手一一對應）提供引擎自己的「確認未進」，避免整球留在「無法判定」。
     */
    public void engine(double t,int shotCount,int madeCount,double lastShotTime,List<String> engineOutcomes){
        hybrid=true;
        if(madeCount>engineMade)engineMakes.add(t);engineMade=madeCount;
        while(engineShots<shotCount){
            engineShots++;Shot shot=new Shot(shots.size()+1,lastShotTime>=0?lastShotTime:t);shots.add(shot);
            if(flight!=null&&flight.shot==null&&Math.abs(flight.start-shot.time)<=2.5){flight.shot=shot;shot.outcome=flight.outcome;}
            else if(state==State.FLIGHT&&tentative){tentative=false;flight=new Flight(flightStart);flight.shot=shot;}
            else{ // the judge did not see this release (no pose, ball hidden): follow the ball to the rim from now
                shot.late=true;
                flight=new Flight(t);flight.shot=shot;
                state=State.FLIGHT;flightStart=t;tentative=false;lastDistance=-1;recede=0;inNet=false;nearCentred=false;nearTime=-1;prevT=-100;
                seenAbove=false;lastShot=t;
            }
        }
        // Still undecided a few seconds later: use the engine's own make, if it gave one near this shot.
        for(Shot shot:shots)if(shot.outcome.equals(UNSURE)&&t-shot.time>4&&!(flight!=null&&flight.shot==shot&&state==State.FLIGHT))
            for(int i=0;i<engineMakes.size();i++){double m=engineMakes.get(i);if(m>=shot.time-.5&&m<=shot.time+4){shot.outcome=MADE;engineMakes.remove(i);break;}} // each engine make used once (Codex review #6)
        // 1.9 嚴格模式：判官沒看到出手、事後才收到的球，以引擎（穿框判定）已確定的結果為準。
        if(engineOutcomes!=null)for(Shot shot:shots)if(shot.late&&shot.id-1<engineOutcomes.size()){
            String e=engineOutcomes.get(shot.id-1);
            if(MADE.equals(e))shot.outcome=MADE;else if(MISSED.equals(e)&&!MADE.equals(shot.outcome))shot.outcome=MISSED;
            if(flight!=null&&flight.shot==shot)flight.outcome=shot.outcome;
        }
        if(engineOutcomes!=null)for(Shot shot:shots)if(shot.outcome.equals(UNSURE)&&t-shot.time>4&&shot.id-1<engineOutcomes.size()&&MISSED.equals(engineOutcomes.get(shot.id-1))
            &&!(flight!=null&&flight.shot==shot&&state==State.FLIGHT))shot.outcome=MISSED;
        recount();
    }
    private void recount(){if(!hybrid)return;int m=0;for(Shot s:shots)if(s.outcome.equals(MADE))m++;made=m;}

    private record Body(float shoulderY,float hipY,float torso,Joint left,Joint right) {
        static Body of(List<Joint> p){
            if(p==null||p.size()<33)return null;
            Joint ls=p.get(L_SH),rs=p.get(R_SH),lh=p.get(L_HIP),rh=p.get(R_HIP),lw=p.get(L_WR),rw=p.get(R_WR);
            if(!ok(ls)||!ok(rs)||!ok(lh)||!ok(rh))return null;
            float sy=(ls.y()+rs.y())/2,hy=(lh.y()+rh.y())/2,sx=(ls.x()+rs.x())/2,hx=(lh.x()+rh.x())/2;
            float torso=(float)Math.hypot(sx-hx,sy-hy);if(torso<8)return null;
            return new Body(Math.min(ls.y(),rs.y()),hy,torso,ok(lw)?lw:null,ok(rw)?rw:null);
        }
        boolean handsUp(){return left!=null&&left.y()<shoulderY||right!=null&&right.y()<shoulderY;}
        float handDistance(Detection b){
            float best=Float.MAX_VALUE;
            for(Joint w:new Joint[]{left,right})if(w!=null)best=Math.min(best,(float)Math.hypot(b.x()-w.x(),b.y()-w.y()));
            return best;
        }
    }
    private static boolean ok(Joint j){return j!=null&&j.confidence()>=.5f&&Float.isFinite(j.x())&&Float.isFinite(j.y());}
}
