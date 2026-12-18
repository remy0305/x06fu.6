package com.swishai.mobile;

/**
 * Camera distance advice from the rim's width in a frame whose long side is 640 px.
 * 1.8 thresholds (18 / 28 px) came from single-stage detection. 1.12 looks at the rim and the ball
 * in high-resolution crops: replay of 10 labelled clips shrunk to an 11-15 px rim counted 56/58 shots
 * (same clips at full size: 58/58) with the same make error (5/22), so 1.12 accepts much smaller rims.
 */
public final class FramingAdvice {
    public enum Level { SEARCHING, TOO_FAR, USABLE, GOOD }
    public static final float TOO_FAR_BELOW=10f, GOOD_FROM=14f;
    public record Advice(Level level,float rimPx,String text) {}
    /** rimWidth and frame size in the analysed frame's pixels; null rim means not found yet. */
    public static Advice of(Float rimWidth,int frameWidth,int frameHeight){
        if(rimWidth==null||frameWidth<=0||frameHeight<=0||!Float.isFinite(rimWidth)||rimWidth<=0)
            return new Advice(Level.SEARCHING,-1,"找籃框中 · 讓整個籃框入鏡");
        float px=rimWidth*640f/Math.max(frameWidth,frameHeight);
        String size=String.format(java.util.Locale.TAIWAN,"籃框 %.0f px",px);
        if(px<TOO_FAR_BELOW)return new Advice(Level.TOO_FAR,px,"太遠了 · "+size+"\n往前移一點");
        if(px<GOOD_FROM)return new Advice(Level.USABLE,px,"距離可用 · "+size+"\n出手會準，進球可能漏算");
        return new Advice(Level.GOOD,px,"距離剛好 · "+size);
    }
}
