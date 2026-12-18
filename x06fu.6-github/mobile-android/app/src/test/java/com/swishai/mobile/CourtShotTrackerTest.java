package com.swishai.mobile;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class CourtShotTrackerTest {
    private final CourtCalibration calibration=new CourtCalibration(new double[]{.25,.2,.75,.2,.75,.8,.25,.8});
    private List<AnalysisEngine.Joint> pose(float x,float y,float confidence){List<AnalysisEngine.Joint> p=new ArrayList<>();for(int i=0;i<33;i++)p.add(new AnalysisEngine.Joint(x,y,confidence));return p;}
    private AnalysisEngine.Shot shot(Double release){var s=new AnalysisEngine.Shot(1,1,"HAND_RELEASE");s.releaseTime=release;return s;}
    private CourtShotTracker stable(){CourtShotTracker tracker=new CourtShotTracker();tracker.observe(List.of(pose(500,500,1)),0,1000,1000,calibration);tracker.observe(List.of(pose(500,500,1)),.25,1000,1000,calibration);return tracker;}
    @Test public void usesPreReleaseFeetInsteadOfConfirmationOrLanding(){
        CourtShotTracker tracker=stable();tracker.observe(List.of(pose(800,600,1)),.75,1000,1000,calibration);var s=shot(.5);var p=tracker.points(List.of(s)).get(0);
        assertEquals(0,p.x(),1e-7);assertEquals(2.9,p.y(),1e-7);
        tracker.observe(List.of(pose(800,600,1)),1,1000,1000,calibration);s.outcome="確認進球";p=tracker.points(List.of(s)).get(0);assertEquals(0,p.x(),1e-7);assertEquals("確認進球",p.outcome());
    }
    @Test public void missingReleaseStaysUnlocated(){assertNull(stable().points(List.of(shot(null))).get(0).x());}
    @Test public void staleFeetAreNotAssignedToNewShot(){assertNull(stable().points(List.of(shot(1.5))).get(0).x());}
    @Test public void aSingleSampleIsInsufficient(){CourtShotTracker t=new CourtShotTracker();t.observe(List.of(pose(500,500,1)),.25,1000,1000,calibration);assertNull(t.points(List.of(shot(.5))).get(0).x());}
    @Test public void repeatedCachedPoseDoesNotFakeStability(){CourtShotTracker t=new CourtShotTracker();for(int i=0;i<5;i++)t.observe(List.of(pose(500,500,1)),.25,1000,1000,calibration);assertNull(t.points(List.of(shot(.5))).get(0).x());}
    @Test public void lowConfidenceAndMultiplePeopleClearGroundEvidence(){CourtShotTracker t=stable();t.observe(List.of(pose(500,500,.4f)),.4,1000,1000,calibration);assertNull(t.points(List.of(shot(.5))).get(0).x());t=stable();t.observe(List.of(pose(500,500,1),pose(600,500,1)),.4,1000,1000,calibration);assertNull(t.points(List.of(shot(.5))).get(0).x());}
    @Test public void cameraRebindClearsFootEvidenceButKeepsAlreadyLocatedShots(){CourtShotTracker t=stable();assertNotNull(t.points(List.of(shot(.5))).get(0).x());t.clearTemporal();assertNotNull(t.points(List.of(shot(.5))).get(0).x());var next=new AnalysisEngine.Shot(2,2,"HAND_RELEASE");next.releaseTime=1.;assertNull(t.points(List.of(next)).get(0).x());}
    @Test public void noCalibrationNeverCreatesPosition(){CourtShotTracker t=stable();t.observe(List.of(pose(500,500,1)),.4,1000,1000,null);assertNull(t.points(List.of(shot(.5))).get(0).x());}
}
