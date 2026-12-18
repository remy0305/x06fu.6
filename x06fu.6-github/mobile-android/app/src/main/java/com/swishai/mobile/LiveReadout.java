package com.swishai.mobile;
import java.util.Locale;
import com.swishai.mobile.AnalysisEngine.*;

public final class LiveReadout {
    public static String format(Double value){return value==null||!Double.isFinite(value)?"無法確認":String.format(Locale.TAIWAN,"%.1f°",value);}
    public static String state(AnalysisEngine engine){
        if(engine.debug.result.equals("MADE"))return "進球";
        if(engine.debug.result.equals("MISS"))return "未進";
        if(engine.debug.result.equals("UNKNOWN"))return "無法確認";
        if(engine.debug.above!=null&&!engine.debug.ballDetected||engine.debug.ballDetected&&engine.debug.hoop==null)return "無法確認";
        if(engine.debug.above!=null)return "追蹤中";
        if(engine.state.equals("確認進球"))return "進球";
        if(engine.state.equals("確認未進"))return "未進";
        if(engine.state.equals("無法判定"))return "無法確認";
        if(engine.debug.ballDetected||engine.state.equals("疑似投籃，等待判定"))return "追蹤中";
        return "等待投籃";
    }
    public static String angles(AnalysisEngine engine){
        String current="投籃側手肘內角："+format(engine.elbow)+"　前臂仰角："+format(engine.forearm);
        Shot shot=engine.shots.isEmpty()?null:engine.shots.get(engine.shots.size()-1);
        if(shot==null||shot.releaseTime==null||shot.elbow==null||shot.forearm==null){
            String flight=shot!=null&&shot.trajectory!=null?"\n球路上升段：畫面中的估計角度 "+format(shot.trajectory):"";
            return current+"\n離手瞬間：無法確認"+flight;
        }
        // Keep confirmed release measurements until a new shot or explicit statistics reset.
        String release="出手前最後持球 #"+shot.id+" 手肘 "+format(shot.elbow)+"　前臂 "+format(shot.forearm);
        String flight=shot.trajectory==null?"球路估計角度：無法確認":"球路：畫面中的估計角度 "+format(shot.trajectory);
        return current+"\n"+release+"\n"+flight;
    }
}
