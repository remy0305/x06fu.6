package com.swishai.mobile;

import com.swishai.mobile.AnalysisEngine.*;

/** Raised held ball followed by two observed rising, separated points toward a recent rim. */
public final class HandRelease {
    public record Evidence(double heldAt, double confirmedAt, Arm heldArm) {}
    private Point held, separated;
    private Arm heldArm;
    private double scale, radius;
    public void reset(){held=null;separated=null;heldArm=null;}
    public Evidence update(Point ball, Detection detection, Arm arm, Detection hoop, double t){
        if(arm==null||!arm.valid()||hoop==null){reset();return null;}
        if(held!=null&&(t<=held.t()||t-held.t()>.6||
            Math.hypot(arm.shoulder().x()-heldArm.shoulder().x(),arm.shoulder().y()-heldArm.shoulder().y())>.5*scale))reset();
        if(ball==null||detection==null){if(separated!=null&&t-separated.t()>.25)reset();return null;}
        double forearm=Math.hypot(arm.wrist().x()-arm.elbow().x(),arm.wrist().y()-arm.elbow().y());
        if(forearm<8){reset();return null;}
        double r=Math.max(detection.width(),detection.height())/2;
        double distance=Math.hypot(ball.x()-arm.wrist().x(),ball.y()-arm.wrist().y());
        boolean raised=ball.y()+r<arm.shoulder().y()&&arm.wrist().y()<arm.shoulder().y();
        if(raised&&distance<=.45*forearm+r){
            held=ball;heldArm=arm;scale=forearm;radius=r;separated=null;return null;
        }
        if(held==null)return null;
        // A moving wrist alone, dropped ball, or chest pass cannot establish release.
        boolean away=distance>=.8*scale+radius;
        boolean rising=held.y()-ball.y()>=.35*scale;
        double startX=Math.abs(held.x()-hoop.x()),endX=Math.abs(ball.x()-hoop.x());
        boolean toward=endX<=startX-.15*scale||
            (startX<=.6*hoop.width()&&endX<=.6*hoop.width());
        if(!raised||!away||!rising||!toward||hoop.y1()>=held.y()-radius){separated=null;return null;}
        if(separated==null){separated=ball;return null;}
        double dt=ball.t()-separated.t();
        if(dt<=0)return null;
        if(dt>.25){reset();return null;}
        if(ball.y()>=separated.y()-Math.max(1,.03*scale)){separated=null;return null;}
        if(ball.t()-held.t()<.08)return null;
        Evidence result=new Evidence(held.t(),ball.t(),heldArm);reset();return result;
    }
}
