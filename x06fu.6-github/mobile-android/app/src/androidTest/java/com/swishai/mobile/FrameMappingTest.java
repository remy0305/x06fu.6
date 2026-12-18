package com.swishai.mobile;

import android.graphics.*;
import android.util.Size;
import androidx.camera.core.ImageInfo;
import androidx.camera.core.ImageProxy;
import androidx.camera.view.transform.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.lang.reflect.Proxy;

@androidx.annotation.OptIn(markerClass = androidx.camera.view.TransformExperimental.class)
@RunWith(AndroidJUnit4.class)
public class FrameMappingTest {
    private ImageProxy image(Rect crop,int rotation){
        ImageInfo info=(ImageInfo)Proxy.newProxyInstance(ImageInfo.class.getClassLoader(),new Class[]{ImageInfo.class},(p,m,a)->m.getName().equals("getRotationDegrees")?rotation:null);
        return (ImageProxy)Proxy.newProxyInstance(ImageProxy.class.getClassLoader(),new Class[]{ImageProxy.class},(p,m,a)->switch(m.getName()){
            case "getWidth"->640;case "getHeight"->480;case "getCropRect"->crop;case "getImageInfo"->info;default->null;
        });
    }
    @Test public void actualCropRotationAndMirrorPipelineAligns(){
        Rect crop=new Rect(100,50,500,350);
        for(int rotation:new int[]{0,90,180,270})for(boolean mirrored:new boolean[]{false,true}){
            ImageProxyTransformFactory factory=new ImageProxyTransformFactory();factory.setUsingCropRect(true);factory.setUsingRotationDegrees(true);
            OutputTransform source=factory.getOutputTransform(image(crop,rotation));
            Matrix targetMatrix=new Matrix();targetMatrix.setRectToRect(new RectF(-1,-1,1,1),new RectF(20,40,380,680),Matrix.ScaleToFit.FILL);
            if(mirrored)targetMatrix.postScale(-1,1,200,360);
            OutputTransform target=new OutputTransform(targetMatrix,new Size(crop.width(),crop.height()));
            int width=rotation%180==0?crop.width():crop.height(),height=rotation%180==0?crop.height():crop.width();
            Matrix mapping=FrameMapping.toPreview(source,target,width,height);
            for(float[] original:new float[][]{{0,0},{400,0},{0,300},{200,150},{100,80}}){
                float x=original[0],y=original[1];
                float[] upright=switch(rotation){case 90->new float[]{300-y,x};case 180->new float[]{400-x,300-y};case 270->new float[]{y,400-x};default->new float[]{x,y};};
                float[] expected={2*x/400-1,2*y/300-1};targetMatrix.mapPoints(expected);mapping.mapPoints(upright);
                assertEquals("X rotation="+rotation+" mirror="+mirrored,expected[0],upright[0],.02);
                assertEquals("Y rotation="+rotation+" mirror="+mirrored,expected[1],upright[1],.02);
            }
        }
    }
}
