package com.swishai.mobile;
import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** Pick one complete arm, never splice joints or assume all players shoot right-handed. */
public final class PoseSelection {
    public static boolean needsPose(boolean skeleton,boolean angles){return skeleton||angles;}
    private record Candidate(Arm arm,double priority) {}
    public static Arm select(List<List<Joint>> poses,List<Detection> detections){
        List<Candidate> choices=new ArrayList<>();
        for(List<Joint> pose:poses){
            if(pose.size()<33)continue;
            float cx=(pose.get(11).x()+pose.get(12).x()+pose.get(23).x()+pose.get(24).x())/4;
            float cy=(pose.get(11).y()+pose.get(12).y()+pose.get(23).y()+pose.get(24).y())/4;
            double shooter=0;
            for(Detection d:detections)if(d.cls()==4&&d.confidence()>=.25&&cx>=d.x1()&&cx<=d.x2()&&cy>=d.y1()&&cy<=d.y2())shooter=Math.min(shooter,-d.confidence()*10000);
            for(int[] indices:new int[][]{{11,13,15},{12,14,16}}){
                Arm arm=new Arm(pose.get(indices[0]),pose.get(indices[1]),pose.get(indices[2]));
                Double elbow=AnalysisEngine.elbowAngle(arm),forearm=AnalysisEngine.forearmAngle(arm);
                if(elbow==null||forearm==null)continue;
                double ballDistance=Double.POSITIVE_INFINITY;
                for(Detection d:detections)if(d.cls()==0&&d.confidence()>=.15)ballDistance=Math.min(ballDistance,Math.hypot(d.x()-arm.wrist().x(),d.y()-arm.wrist().y()));
                if(Double.isInfinite(ballDistance)&&shooter==0&&poses.size()!=1)continue;
                double priority=shooter+(Double.isInfinite(ballDistance)?-forearm*2:ballDistance);
                choices.add(new Candidate(arm,priority));
            }
        }
        choices.sort(Comparator.comparingDouble(Candidate::priority));
        if(choices.isEmpty()||choices.size()>1&&Math.abs(choices.get(0).priority-choices.get(1).priority)<15)return null;
        return choices.get(0).arm;
    }
}
