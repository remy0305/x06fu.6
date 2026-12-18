package com.swishai.mobile;

/** Full-frame input size with hysteresis; never resize during an active hoop crossing. */
public final class LiveResolution {
    public static int choose(int current,AnalysisEngine.Detection hoop,boolean crossing){
        if(crossing)return current;
        if(hoop==null)return 512;
        if(current==416)return hoop.width()<30||hoop.height()<26?512:416;
        return hoop.width()>=36&&hoop.height()>=32?416:512;
    }
}
