package com.swishai.mobile;

/** Monotonic timings from real CameraX callbacks; drawing counted once per result. */
final class LiveCameraMetrics {
    private int captured,completed,drawn;
    private double captureFirst,captureLast;
    private long firstComplete,lastComplete,firstDraw,lastDraw;
    private double processingMs,captureToCompleteMs,captureToDrawMs;
    record Sample(int captured,int completed,int drawn,double captureFps,double analysisFps,double overlayDrawFps,
                  double meanProcessingMs,double meanCaptureToCompleteMs,double meanCaptureToDrawMs) {}
    synchronized void reset(){captured=completed=drawn=0;captureFirst=captureLast=0;firstComplete=lastComplete=firstDraw=lastDraw=0;processingMs=captureToCompleteMs=captureToDrawMs=0;}
    synchronized void capture(double timestamp){if(captured++==0)captureFirst=timestamp;captureLast=timestamp;}
    synchronized void complete(long received,long now,double processing){if(completed++==0)firstComplete=now;lastComplete=now;processingMs+=processing;captureToCompleteMs+=(now-received)/1e6;}
    synchronized void draw(long received,long now){if(drawn++==0)firstDraw=now;lastDraw=now;captureToDrawMs+=(now-received)/1e6;}
    synchronized Sample sample(){return new Sample(captured,completed,drawn,
        captured<2?0:(captured-1)/Math.max(.001,captureLast-captureFirst),
        completed<2?0:(completed-1)*1e9/Math.max(1,lastComplete-firstComplete),
        drawn<2?0:(drawn-1)*1e9/Math.max(1,lastDraw-firstDraw),
        completed==0?0:processingMs/completed,completed==0?0:captureToCompleteMs/completed,drawn==0?0:captureToDrawMs/drawn);}
}
