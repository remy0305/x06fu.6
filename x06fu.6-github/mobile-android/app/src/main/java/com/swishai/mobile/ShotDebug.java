package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** Basket model boxes include structure above the rim; lines share geometry with the overlay. */
public final class ShotDebug {
    public static final float ZONE_HALF_WIDTH=.6f;
    /** 1.9：穿框判定的水平範圍（±框寬倍數）。預設 = 舊值 0.6；嚴格模式由 DetectionConfig.makeZoneHalfWidthRims 設定。 */
    public float zone=ZONE_HALF_WIDTH;
    public static float entryLine(Detection h){return h.y1()+.2f*h.height();}
    // Leave a fixed 15% margin at the model box bottom (net/box jitter), below the center line.
    // The overlay uses this same line and the observed ball center must still cross it.
    public static float exitLine(Detection h){return h.y1()+.85f*h.height();}
    private Detection attemptHoop;
    private Point upwardObservation;
    private float aboveConfidence;
    private float currentConfidence;
    private float lastBallWidth;
    private boolean curvedEvidence;
    private final ArrayList<Point> strongPath=new ArrayList<>();
    public static final boolean DEBUG_VISUALIZATION=true;
    public Detection hoop;
    public Point previous,ball,above;
    public boolean entry,center,exit,down,inside,ballDetected,basketDetected;
    public String state="IDLE",result="PENDING",reason="";
    public double finished=-100;
    public final ArrayList<String> history=new ArrayList<>();
    public final ArrayList<Point> path=new ArrayList<>();
    private void state(String value){if(!state.equals(value)){state=value;history.add(value);if(history.size()>12)history.remove(0);}}
    private void finish(String value,String why,double t){result=value;reason=why;finished=t;state(value);above=null;attemptHoop=null;upwardObservation=null;}
    public void reset(){previous=ball=above=upwardObservation=null;entry=center=exit=down=inside=curvedEvidence=false;result="PENDING";reason="";state="IDLE";finished=-100;history.clear();path.clear();strongPath.clear();hoop=attemptHoop=null;}
    private boolean crossing(float line,Point a,Point b){if(a==null||a.y()>=b.y()||a.y()>line||b.y()<=line)return false;
        double x=a.x()+(b.x()-a.x())*(line-a.y())/(b.y()-a.y());
        if(Math.abs(x-hoop.x())<=zone*hoop.width())return true;
        return curvedCrossing(line,a,b);
    }
    private boolean curvedCrossing(float line,Point a,Point b){
        if(currentConfidence<.3f||aboveConfidence<.3f||b.t()-a.t()>.55||b.t()-a.t()<.08
            ||Math.abs(b.x()-hoop.x())>zone*hoop.width())return false;
        Point p2=null,p1=null,p0=null;
        for(int i=strongPath.size()-1;i>=0;i--){Point p=strongPath.get(i);
            if(p.t()>a.t()+.000001)continue;
            if(p2==null){if(Math.abs(p.t()-a.t())>.000001)return false;p2=p;}
            else if(p1==null&&p2.t()-p.t()>=.08)p1=p;
            else if(p1!=null&&p1.t()-p.t()>=.08){p0=p;break;}
        }
        if(p0==null||p2.t()-p0.t()>.65)return false;
        double d01=(p1.y()-p0.y())/(p1.t()-p0.t()),d12=(p2.y()-p1.y())/(p2.t()-p1.t());
        double acceleration=(d12-d01)/(p2.t()-p0.t()),velocity=d12+acceleration*(p2.t()-p1.t());
        if(acceleration<10||acceleration>4000)return false;
        double dt=b.t()-p2.t(),end=p2.y()+velocity*dt+acceleration*dt*dt;
        if(Math.abs(end-b.y())>Math.max(8,.45*hoop.height()))return false;
        double discriminant=velocity*velocity+4*acceleration*(line-p2.y());
        if(discriminant<0)return false;
        double elapsed=(-velocity+Math.sqrt(discriminant))/(2*acceleration);
        if(elapsed<0||elapsed>dt)return false;
        double vx=(p2.x()-p1.x())/(p2.t()-p1.t()),oldVx=(p1.x()-p0.x())/(p1.t()-p0.t());
        if(vx*oldVx<0||Math.abs(vx-oldVx)>Math.max(30,.5*Math.max(Math.abs(vx),Math.abs(oldVx))))return false;
        double crossingX=p2.x()+vx*elapsed;
        if(Math.abs(crossingX-hoop.x())>zone*hoop.width())return false;
        curvedEvidence=true;return true;
    }
    public boolean update(List<Detection> detections,Detection target,double t,boolean fresh){
        return update(detections,target,t,fresh,null);
    }
    public boolean update(List<Detection> detections,Detection target,double t,boolean fresh,Detection preferredBall){
        hoop=fresh?(above!=null&&attemptHoop!=null?attemptHoop:target):null;basketDetected=detections.stream().anyMatch(d->d.cls()==3&&d.confidence()>=.5);
        ballDetected=detections.stream().anyMatch(d->d.cls()==0&&d.confidence()>=.05);
        down=inside=false;
        if(target==null||!fresh){if(above!=null)finish("UNKNOWN","Basket tracking lost",t);return false;}
        boolean activeEntry=above!=null&&entry&&result.equals("PENDING");
        float acquisitionWidth=activeEntry?1.5f:3f,acquisitionHeight=activeEntry?2f:4f;
        float preferredWidth=activeEntry?acquisitionWidth:4.5f;
        boolean supportedPreferred=preferredBall!=null&&preferredBall.cls()==0&&preferredBall.confidence()>=.08&&Math.abs(preferredBall.x()-hoop.x())<preferredWidth*hoop.width()&&preferredBall.y()>hoop.y1()-acquisitionHeight*hoop.height()&&preferredBall.y()<hoop.y2()+2*hoop.height();
        double minimumConfidence=supportedPreferred||(ball!=null&&t-ball.t()<=1)?.05:.15;
        List<Detection> candidates=new ArrayList<>();for(Detection d:detections)if(d.cls()==0&&d.confidence()>=minimumConfidence&&Math.abs(d.x()-hoop.x())<(d.equals(preferredBall)&&d.confidence()>=.3?preferredWidth:acquisitionWidth)*hoop.width()&&d.y()>hoop.y1()-acquisitionHeight*hoop.height()){
            // A weak, basket-sized or larger blob is not evidence of the ball at the rim.
            if(d.confidence()<.3f&&(d.width()>hoop.width()||d.height()>hoop.width()))continue;
            boolean nearby=d.y()<hoop.y2()+2*hoop.height();
            boolean exitRecovery=activeEntry&&center&&ball!=null&&t-ball.t()<=.8&&d.confidence()>=.3&&d.y()<hoop.y2()+6*hoop.height()&&crossing(exitLine(hoop),ball,new Point(t,d.x(),d.y()));
            if(nearby||exitRecovery)candidates.add(d);
        }
        if(candidates.isEmpty()){if(ball!=null&&t-ball.t()>1&&above!=null)finish("UNKNOWN","Ball tracking lost before exit",t);return false;}
        Point last=ball;
        if(last!=null&&t-last.t()>1){if(above!=null)finish("UNKNOWN","Ball tracking lost before exit",t);last=null;above=null;entry=center=exit=false;path.clear();}
        final Point anchor=last;float expectedX=last==null?0:last.x(),expectedY=last==null?0:last.y();
        if(last!=null&&previous!=null&&last.t()>previous.t()&&last.t()-previous.t()<=.4&&t-last.t()<=.4){
            double ratio=(t-last.t())/(last.t()-previous.t());
            double dx=(last.x()-previous.x())*ratio,dy=(last.y()-previous.y())*ratio;
            double limit=2.5*hoop.width(),factor=Math.min(1,limit/Math.max(1,Math.hypot(dx,dy)));
            expectedX+=dx*factor;expectedY+=dy*factor;
        }
        final float px=expectedX,py=expectedY;
        candidates.sort(Comparator.comparingDouble(d->d.equals(preferredBall)?-1e9:anchor==null?-d.confidence():Math.hypot(d.x()-px,d.y()-py)));
        Point earlier=previous;
        Detection chosen=candidates.get(0);
        if(above!=null&&last!=null&&lastBallWidth>0&&t-last.t()<=.6
            &&chosen.y()>entryLine(hoop)&&chosen.width()>1.65f*lastBallWidth){
            finish("UNKNOWN","Ball identity uncertain: size changed during crossing",t);return false;
        }
        currentConfidence=chosen.confidence();lastBallWidth=chosen.width();previous=last;ball=new Point(t,chosen.x(),chosen.y());
        down=previous!=null&&ball.y()>previous.y();inside=Math.abs(ball.x()-hoop.x())<=zone*hoop.width();
        if(!result.equals("PENDING")&&t-finished<.5)return false;
        if(!result.equals("PENDING")){result="PENDING";reason="";history.clear();above=null;entry=center=exit=curvedEvidence=false;path.clear();strongPath.clear();previous=null;}
        if(entry&&previous!=null&&ball.y()<previous.y()-.2*hoop.height()){
            if(upwardObservation!=null&&t-upwardObservation.t()<=.4&&ball.y()<=upwardObservation.y()-.05*hoop.height()){
                finish("MISS","Ball bounced upward before crossing exit line (two observations)",t);return false;
            }
            // A single upward detector jump is not proof of a bounce; keep the last supported point.
            upwardObservation=ball;ball=previous;previous=earlier;down=inside=false;reason="Upward observation awaiting confirmation";return false;
        }
        upwardObservation=null;if(result.equals("PENDING"))reason="";
        path.add(ball);path.removeIf(p->t-p.t()>1.5);
        if(chosen.confidence()>=.3f)strongPath.add(ball);strongPath.removeIf(p->t-p.t()>1.5);
        if(above==null)state("BALL_DETECTED");
        float entryLine=entryLine(hoop),centerLine=hoop.y1()+.5f*hoop.height(),exitLine=exitLine(hoop);
        if(ball.y()<entryLine-.08*hoop.height()){above=ball;aboveConfidence=chosen.confidence();attemptHoop=hoop;entry=center=exit=curvedEvidence=false;state("ABOVE_HOOP");}
        if(above==null)return false;
        if(t-above.t()>1.2){finish("UNKNOWN","Incomplete crossing timed out",t);return false;}
        // A long occlusion ending beside the rim cannot prove a pass through it by drawing a
        // straight chord. Keep short observed departures and already observed exit crossings.
        if(previous!=null&&down&&!inside&&!exit&&t-previous.t()>.35&&ball.y()>entryLine){
            finish("UNKNOWN","Ball reappeared outside scoring zone after occlusion",t);return false;
        }
        if(previous!=null&&down&&!inside&&chosen.confidence()<.3f&&t-previous.t()>.2&&ball.y()>entryLine){
            finish("UNKNOWN","Sparse crossing ended with weak ball detection",t);return false;
        }
        if(!entry&&ball.y()>entryLine&&down){if(crossing(entryLine,above,ball)){entry=true;state("ENTERING_HOOP");}else{finish("MISS","Ball did not cross entry inside scoring zone",t);return false;}}
        if(entry&&crossing(centerLine,previous,ball)){center=true;state("INSIDE_HOOP");}
        if(center&&crossing(exitLine,previous,ball)){exit=true;state("BELOW_HOOP");}
        boolean shortObservedCrossing=aboveConfidence>=.3f&&chosen.confidence()>=.3f
            &&previous!=null&&previous.t()==above.t()&&t-previous.t()<=.35
            &&Math.abs(previous.x()-hoop.x())<=zone*hoop.width()
            &&inside&&chosen.width()<=.6f*hoop.width();
        if(entry&&center&&exit&&(path.size()>=3||shortObservedCrossing)){
            finish("MADE",curvedEvidence?"Observed above and below: ordered crossings supported by recent parabola":shortObservedCrossing&&path.size()<3?"Two reliable observations: ordered Entry > Center > Exit within 0.35s":"Above > Entry > Center > Exit (downward)",t);return true;
        }
        if(entry&&!inside&&!exit){finish("MISS","Ball left scoring zone before crossing exit line",t);return false;}
        return false;
    }
    private String yes(boolean b){return b?"YES":"NO";}
    public List<String> lines(){List<String> lines=new ArrayList<>(List.of("Shot State: "+state,"Shot Result: "+result,reason,
        "Ball detected: "+yes(ballDetected),"Basket detected: "+yes(basketDetected),"Ball moving downward: "+yes(down),
        "Ball above hoop: "+yes(ball!=null&&hoop!=null&&ball.y()<entryLine(hoop)),"Ball inside hoop X range: "+yes(inside),
        "Ball crossed entry line: "+yes(entry),"Ball crossed center line: "+yes(center),"Ball crossed exit line: "+yes(exit)));
        if(ball!=null){lines.add(String.format(Locale.US,"Ball X: %.1f  Ball Y: %.1f",ball.x(),ball.y()));}
        if(previous!=null&&ball!=null){lines.add(String.format(Locale.US,"Previous Ball X: %.1f  Y: %.1f",previous.x(),previous.y()));double dt=ball.t()-previous.t();if(dt>0)lines.add(String.format(Locale.US,"Velocity X: %.1f  Y: %.1f px/s",(ball.x()-previous.x())/dt,(ball.y()-previous.y())/dt));}
        if(hoop!=null){lines.add(String.format(Locale.US,"Hoop X1: %.1f Y1: %.1f",hoop.x1(),hoop.y1()));lines.add(String.format(Locale.US,"Hoop X2: %.1f Y2: %.1f",hoop.x2(),hoop.y2()));if(ball!=null)lines.add(String.format(Locale.US,"Relative X: %.2f Y: %.2f",(ball.x()-hoop.x())/hoop.width(),(ball.y()-hoop.y())/hoop.height()));}
        for(String step:history)lines.add("State > "+step);return lines;
    }
}
