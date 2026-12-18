package com.swishai.mobile;
import android.graphics.Matrix;
import androidx.camera.view.transform.*;
/** Input bitmap is the rotated ImageProxy crop, not the unrotated full sensor image. */
@androidx.annotation.OptIn(markerClass = androidx.camera.view.TransformExperimental.class)
public final class FrameMapping {
    public static Matrix toPreview(OutputTransform source,OutputTransform target,int width,int height){
        float[] input={0,0,width,0,0,height};float[] output=input.clone();
        new CoordinateTransform(source,target).mapPoints(output);
        Matrix result=new Matrix();
        if(!result.setPolyToPoly(input,0,output,0,3))throw new IllegalArgumentException("Invalid preview geometry");
        return result;
    }
}
