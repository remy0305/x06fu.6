package com.swishai.mobile;
import android.graphics.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class NcnnProductionTest {
    @Test public void productionAdapterPreservesStrongBallDetectionsAndPose()throws Exception{
        var instrumentation=InstrumentationRegistry.getInstrumentation();var context=instrumentation.getTargetContext();
        try(Detector onnx=new Detector(context,"CPU4");Detector ncnn=new Detector(context,"NCNN_FP16_CPU")){
            onnx.resolution=416;onnx.analyzePose=false;ncnn.analyzePose=false;
            assertTrue(ncnn.isNcnn());
            for(int index:new int[]{0,80,120,160,200,240,280,320,360,400,440,480,502}){
                Bitmap image;
                try(var stream=instrumentation.getContext().getAssets().open(String.format(java.util.Locale.US,"format-ab/%05d.jpg",index))){image=BitmapFactory.decodeStream(stream);}
                assertNotNull(image);
                try{
                    var reference=onnx.detect(image,index/30.);var candidate=ncnn.detect(image,index/30.);
                    for(var ball:reference.detections())if(ball.cls()==0&&ball.confidence()>=.3)assertTrue("Missing strong ball at "+index,candidate.detections().stream().anyMatch(d->d.cls()==0&&d.confidence()>=.15&&YoloDecoder.iou(ball,d)>=.5));
                    assertTrue(candidate.poses().isEmpty());
                    if(index==120)assertNotNull("Preserved lazy MediaPipe path",ncnn.detectPose(image,index/30.,candidate.detections()));
                }finally{image.recycle();}
            }
            ncnn.close();ncnn.close();
        }
    }
    @Test public void static416ModelRejectsWrongSizeInsteadOfIncorrectBoxes()throws Exception{
        try(Detector detector=new Detector(InstrumentationRegistry.getInstrumentation().getTargetContext(),"NCNN_FP16_CPU")){
            detector.resolution=512;detector.analyzePose=false;Bitmap image=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
            try{assertThrows(IllegalArgumentException.class,()->detector.detect(image,0));}finally{image.recycle();}
        }
    }
}
