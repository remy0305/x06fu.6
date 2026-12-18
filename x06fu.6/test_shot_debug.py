import unittest,sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent/'BE'))
from scoring import BasketTrajectory
from test_scoring import observations
from analysis_overlay import AnalysisOverlay
from app import GameStats,VideoProcessor,ProcessingMode
import numpy as np

class ShotDebugTests(unittest.TestCase):
    def test_hoop_only_camera_shows_miss_without_inventing_pose_attempt(self):
        stats=GameStats(30);processor=VideoProcessor('test',None,None,False,ProcessingMode.FULL_TRACKING)
        for i,(x,y) in enumerate([(150,60),(150,110),(220,160)]):
            processor._process_observations(observations(x,y),stats,i)
        self.assertEqual(stats.shots_attempted,0)
        self.assertEqual(stats.baskets_made,0)
        self.assertEqual(stats.trajectory.result,'MISS')
    def test_order_and_latched_crossings(self):
        d=BasketTrajectory();results=[]
        for i,y in enumerate([60,95,160,220,225,230]):
            results.append(d.update(observations(150,y),i/30,1,True,.5))
        self.assertEqual(sum(p is not None for p in results),1)
        states=[s for _,s in d.transitions]
        self.assertEqual(states,['BALL_DETECTED','ABOVE_HOOP','ENTERING_HOOP','INSIDE_HOOP','BELOW_HOOP','MADE'])
        self.assertTrue(d.conditions['Ball crossed exit line'])
    def test_side_departure_reason(self):
        d=BasketTrajectory()
        for i,(x,y) in enumerate([(150,60),(150,110),(220,160)]):d.update(observations(x,y),i/30,1,True,.5)
        self.assertEqual(d.result,'MISS');self.assertIn('left scoring zone',d.reason)
    def test_lost_ball_is_unknown(self):
        d=BasketTrajectory();d.update(observations(150,60),0,1,True,.5)
        d.update([observations(150,60)[0]],1.1,1,True,.5)
        self.assertEqual(d.result,'UNKNOWN')
    def test_debug_off_keeps_source_size(self):
        stats=GameStats(30);frame=np.zeros((480,640,3),np.uint8)
        for debug,width in [(True,1060),(False,640)]:
            overlay=AnalysisOverlay({'pose':False,'angles':False,'debug':debug})
            output=overlay.draw(frame.copy(),[],stats,0)
            self.assertEqual(output.shape,(480,width,3))

if __name__=='__main__':unittest.main()
