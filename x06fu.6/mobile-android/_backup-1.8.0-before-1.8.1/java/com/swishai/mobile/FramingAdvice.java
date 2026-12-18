package com.swishai.mobile;

/**
 * Camera distance advice from the rim's width in a frame whose long side is 640 px.
 * Thresholds come from the 2026-12-06 replay of 21 labelled clips: rims of 13-16 px missed
 * 3-8 shots per clip, 19-22 px counted shots almost exactly (makes off by ~1), 30 px was exact.
 */
public final class FramingAdvice {
    public enum Level { SEARCHING, TOO_FAR, USABLE, GOOD }
    public static final float TOO_FAR_BELOW=18f, GOOD_FROM=28f;
    public record Advice(Level level,float rimPx,String text) {}
    /** rimWidth and frame size in the analysed frame's pixels; null rim means not found yet. */
    public static Advice of(Float rimWidth,int frameWidth,int frameHeight){
        if(rimWidth==null||frameWidth<=0||frameHeight<=0||!Float.isFinite(rimWidth)||rimWidth<=0)
            return new Advice(Level.SEARCHING,-1,"找籃框中 · 讓整個籃框入鏡");
        float px=rimWidth*640f/Math.max(frameWidth,frameHeight);
        String size=String.format(java.util.Locale.TAIWAN,"籃框 %.0f px",px);
        if(px<TOO_FAR_BELOW)return new Advice(Level.TOO_FAR,px,"太遠了 · "+size+"\n往前移到三分線附近");
        if(px<GOOD_FROM)return new Advice(Level.USABLE,px,"距離可用 · "+size+"\n出手會準，進球可能漏算");
        return new Advice(Level.GOOD,px,"距離剛好 · "+size);
    }
}
