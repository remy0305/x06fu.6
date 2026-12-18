"""Desktop camera uses the uploaded-video scoring and MediaPipe pipeline."""
import argparse
from pathlib import Path
import sys,time
sys.path.insert(0,str(Path(__file__).resolve().parent/'BE'))
import cv2
from app import GameStats,VideoProcessor,ProcessingMode,Config,get_model
from analysis_overlay import AnalysisOverlay

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--camera',type=int,default=0)
    parser.add_argument('--no-debug',action='store_true')
    args=parser.parse_args()
    model=get_model();cap=cv2.VideoCapture(args.camera)
    if not cap.isOpened():raise RuntimeError('Camera could not be opened')
    stats=GameStats(1000)
    processor=VideoProcessor('webcam',None,None,False,ProcessingMode.FULL_TRACKING)
    overlay=AnalysisOverlay({'debug':not args.no_debug})
    started=time.monotonic()
    try:
        while True:
            ok,frame=cap.read()
            if not ok:break
            timestamp=round((time.monotonic()-started)*1000)
            results=model.predict(frame,conf=.05,verbose=False)
            detections=[{'class':int(b.cls[0]),'confidence':float(b.conf[0]),'box':tuple(map(float,b.xyxy[0]))} for r in results for b in r.boxes]
            processor._process_observations(detections,stats,timestamp)
            overlay.update(frame,detections,stats,timestamp)
            cv2.imshow('SwishAI Shot Debug - Q to close',overlay.draw(frame.copy(),detections,stats,timestamp))
            if cv2.waitKey(1)&255 in (ord('q'),27):break
    finally:
        overlay.close();cap.release();cv2.destroyAllWindows()

if __name__=='__main__':main()
