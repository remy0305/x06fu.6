package com.swishai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class CourtCalibrationTest {
    private final double[] rectangle={.25,.2,.75,.2,.75,.8,.25,.8};
    @Test public void mapsPaintCornersAndInteriorToFloor(){
        CourtCalibration c=new CourtCalibration(rectangle);var a=c.project(.25,.2);var b=c.project(.75,.8);var center=c.project(.5,.5);
        assertEquals(-2.45,a.x(),1e-7);assertEquals(0,a.y(),1e-7);assertEquals(2.45,b.x(),1e-7);assertEquals(5.8,b.y(),1e-7);assertEquals(0,center.x(),1e-7);assertEquals(2.9,center.y(),1e-7);
    }
    @Test public void handlesPerspectiveAndReversedImageWinding(){
        double[] corners={.15,.25,.7,.15,.9,.8,.3,.9};CourtCalibration c=new CourtCalibration(corners);
        for(int i=0;i<4;i++){var p=c.project(corners[2*i],corners[2*i+1]);assertNotNull(p);assertEquals(i==0||i==3?-2.45:2.45,p.x(),1e-7);assertEquals(i<2?0:5.8,p.y(),1e-7);}
        var mirrored=new CourtCalibration(new double[]{.75,.2,.25,.2,.25,.8,.75,.8}).project(.75,.2);assertEquals(-2.45,mirrored.x(),1e-7);
    }
    @Test public void rejectsOutsideImageAndBeyondHalfCourt(){CourtCalibration c=new CourtCalibration(rectangle);assertNull(c.project(Double.NaN,.5));assertNull(c.project(-1,.5));assertNull(c.project(.5,0));}
    @Test(expected=IllegalArgumentException.class) public void crossedCornersRejected(){new CourtCalibration(new double[]{.2,.2,.8,.8,.8,.2,.2,.8});}
    @Test(expected=IllegalArgumentException.class) public void tinyPaintRejected(){new CourtCalibration(new double[]{.2,.2,.21,.2,.21,.21,.2,.21});}
    @Test(expected=IllegalArgumentException.class) public void collinearCornersRejected(){new CourtCalibration(new double[]{.1,.2,.2,.3,.3,.4,.4,.5});}
    @Test(expected=IllegalArgumentException.class) public void missingCornerRejected(){new CourtCalibration(new double[]{.1,.2});}
    @Test(expected=IllegalArgumentException.class) public void nonFiniteCornerRejected(){new CourtCalibration(new double[]{Double.NaN,.2,.8,.2,.8,.8,.2,.8});}
}
