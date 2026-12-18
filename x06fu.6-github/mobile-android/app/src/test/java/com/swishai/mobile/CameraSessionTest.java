package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraSessionTest {
    private CameraSession ready(){CameraSession s=new CameraSession();s.foreground(true);s.permission(true);s.preview(true);s.loaded();return s;}
    @Test public void loadingDisablesStart(){CameraSession s=ready();s.loading();assertFalse(s.start());s.loaded();assertTrue(s.start());}
    @Test public void deniedPermissionNeverStarts(){CameraSession s=ready();s.permission(false);assertFalse(s.start());assertFalse(s.previewReady());s.permission(true);s.preview(true);assertTrue(s.start());}
    @Test public void modelFailureAllowsRetryWithoutClosingPreview(){CameraSession s=ready();s.modelFailed();assertFalse(s.start());assertTrue(s.previewReady());s.loading();s.loaded();assertTrue(s.start());}
    @Test public void duplicateStartHasOneFrameGeneration(){CameraSession s=ready();assertTrue(s.start());int token=s.frameToken();assertFalse(s.start());assertTrue(s.accepts(token));}
    @Test public void stopDoesNotUnbindPreview(){CameraSession s=ready();s.start();int old=s.frameToken();s.stop();assertTrue(s.previewReady());assertTrue(s.modelReady());assertFalse(s.accepts(old));assertTrue(s.start());}
    @Test public void twentyRestartsRejectOldWork(){CameraSession s=ready();for(int i=0;i<20;i++){assertTrue(s.start());int token=s.frameToken();assertTrue(s.accepts(token));s.stop();assertFalse(s.accepts(token));assertTrue(s.previewReady());}}
    @Test public void backgroundSuspendsAndReturningAutomaticallyResumes(){CameraSession s=ready();s.start();int old=s.frameToken();s.foreground(false);assertFalse(s.accepts(old));assertTrue(s.analyzing());assertEquals(-1,s.frameToken());s.foreground(true);s.preview(true);assertTrue(s.accepts(s.frameToken()));assertFalse(s.accepts(old));}
    @Test public void resetInvalidatesQueuedFrameButKeepsAnalysis(){CameraSession s=ready();s.start();int old=s.frameToken();s.reset();assertFalse(s.accepts(old));assertTrue(s.accepts(s.frameToken()));assertTrue(s.previewReady());}
    @Test public void stopWhileSuspendedPreventsAutomaticResume(){CameraSession s=ready();s.start();s.preview(false);s.stop();s.preview(true);assertFalse(s.analyzing());assertEquals(-1,s.frameToken());assertTrue(s.canStart());}
    @Test public void previewFailureRejectsOldFramesAndAutomaticallyResumes(){CameraSession s=ready();s.start();int token=s.frameToken();s.preview(false);assertFalse(s.accepts(token));assertTrue(s.analyzing());assertEquals(-1,s.frameToken());s.preview(true);assertTrue(s.accepts(s.frameToken()));assertFalse(s.accepts(token));}
    @Test public void modelRecoveryRetainsStartRequest(){CameraSession s=ready();s.start();int old=s.frameToken();s.loading();assertTrue(s.analyzing());assertEquals(-1,s.frameToken());s.modelFailed();s.loading();s.loaded();assertTrue(s.accepts(s.frameToken()));assertFalse(s.accepts(old));}
    @Test public void permissionRecoveryRetainsStartRequest(){CameraSession s=ready();s.start();s.permission(false);assertEquals(-1,s.frameToken());s.permission(true);s.preview(true);assertTrue(s.accepts(s.frameToken()));}
}
