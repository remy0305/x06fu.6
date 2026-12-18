package com.swishai.mobile;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import android.graphics.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class HoopFocusRuntimeTest {
    @Test public void cropDetectionsReturnToFullFrameAndCallerRemainsUsable()throws Exception{
        var instrumentation=InstrumentationRegistry.getInstrumentation();
        Bitmap image;try(var input=instrumentation.getContext().getAssets().open("fixture.jpg")){image=BitmapFactory.decodeStream(input);}
        int left=image.getWidth()/4,top=image.getHeight()/4;
        HoopFocus.Region r=new HoopFocus.Region(left,top,image.getWidth()*3/4,image.getHeight()*3/4);
        Bitmap crop=Bitmap.createBitmap(image,left,top,r.width(),r.height());
        try(Detector detector=new Detector(instrumentation.getTargetContext())){
            detector.analyzePose=false;
            var local=detector.detect(crop,1);var full=detector.detectRegion(image,1.1,r);
            assertFalse(image.isRecycled());assertEquals(local.detections().size(),full.detections().size());
            for(int i=0;i<local.detections().size();i++){
                var expected=r.restore(local.detections().get(i));var actual=full.detections().get(i);
                assertEquals(expected.cls(),actual.cls());assertEquals(expected.confidence(),actual.confidence(),.0001);
                assertEquals(expected.x1(),actual.x1(),.01);assertEquals(expected.y1(),actual.y1(),.01);
                assertEquals(expected.x2(),actual.x2(),.01);assertEquals(expected.y2(),actual.y2(),.01);
            }
            detector.detectRegion(image,1.2,null);assertFalse(image.isRecycled());
        }finally{crop.recycle();image.recycle();}
    }
}
