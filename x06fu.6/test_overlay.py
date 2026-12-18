import unittest,sys
from pathlib import Path
from unittest.mock import patch
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parent/'BE'))
from analysis_overlay import arm_angles,BallTrail,AnalysisOverlay
from app import GameStats

def ball(x,y,confidence=.8):return {'class':0,'confidence':confidence,'box':(x-5,y-5,x+5,y+5)}

class OverlayTests(unittest.TestCase):
    def test_elbow_not_capped_at_ninety(self):self.assertAlmostEqual(arm_angles([(0,0,1),(10,0,1),(20,0,1)])[0],180)
    def test_forearm_and_elbow_differ(self):self.assertEqual(arm_angles([(0,10,1),(10,10,1),(20,0,1)]),(135,45))
    def test_low_confidence_is_unknown(self):self.assertEqual(arm_angles([(0,0,1),(10,10,1),(20,0,.2)]),(None,None))
    def test_degenerate_is_unknown(self):self.assertEqual(arm_angles([(0,0,1),(0,0,1),(20,0,1)]),(None,None))
    def test_jump_is_rejected(self):
        trail=BallTrail();trail.update([ball(100,100)],0,500,500)
        self.assertIsNone(trail.update([ball(450,450)],.03,500,500));self.assertEqual(len(trail.points),1)
    def test_gap_clears_trail(self):
        trail=BallTrail();trail.update([ball(100,100)],0,500,500);trail.update([],1,500,500);self.assertFalse(trail.points)
    def test_multiple_balls_are_not_combined(self):self.assertIsNone(BallTrail().update([ball(100,100),ball(300,100)],0,500,500))
    def test_overlapping_duplicate_boxes_are_one_ball(self):self.assertIsNotNone(BallTrail().update([ball(100,100),ball(101,101,.7)],0,500,500))
    def test_confirmed_release_freezes_measurements(self):
        arm=[(100,200,1),(130,150,1),(140,100,1)]
        pose=[(0,0,0)]*33
        for i,p in zip((12,14,16),arm):pose[i]=p
        with patch('analysis_overlay.PoseDetector') as factory:
            factory.return_value.detect.return_value=[pose]
            overlay=AnalysisOverlay();stats=GameStats(20);frame=np.zeros((1000,1000,3),np.uint8)
            for i,(x,y) in enumerate([(140,100),(160,60),(180,20)]):overlay.update(frame,[ball(x,y)],stats,i)
            self.assertEqual(stats.shots_attempted,1);record=overlay.records[0]
            self.assertIsNotNone(record['elbow_angle']);self.assertIsNotNone(record['forearm_elevation_2d']);self.assertAlmostEqual(record['initial_ball_angle_2d'],63.43,places=1)
    def test_pose_without_ball_has_no_fake_release(self):
        overlay=AnalysisOverlay({'pose':False,'angles':False});stats=GameStats(30);stats.register_shot(0)
        overlay.update(np.zeros((100,100,3),np.uint8),[],stats,0)
        self.assertIsNone(overlay.records[0]['elbow_angle']);self.assertEqual(overlay.records[0]['result'],'無法判定')
    def test_late_ball_uses_recent_pose_and_short_extrapolation(self):
        pose=[(0,0,0)]*33
        for i,p in zip((12,14,16),[(360,700,1),(390,650,1),(400,600,1)]):pose[i]=p
        with patch('analysis_overlay.PoseDetector') as factory:
            factory.return_value.detect.return_value=[pose]
            overlay=AnalysisOverlay();stats=GameStats(20);frame=np.zeros((1000,1000,3),np.uint8)
            overlay.update(frame,[],stats,0)
            for idx,(x,y) in zip((2,3,4),[(420,560),(430,540),(440,520)]):overlay.update(frame,[ball(x,y)],stats,idx)
            self.assertEqual(stats.shots_attempted,1)
            self.assertEqual(overlay.records[0]['release_method'],'短時間球路回推與姿勢紀錄')
            self.assertEqual(overlay.records[0]['release_time'],0)
    def test_dribble_by_lowered_hand_is_not_a_release(self):
        pose=[(0,0,0)]*33
        for i,p in zip((12,14,16),[(100,100,1),(100,200,1),(100,250,1)]):pose[i]=p
        with patch('analysis_overlay.PoseDetector') as factory:
            factory.return_value.detect.return_value=[pose]
            overlay=AnalysisOverlay();stats=GameStats(20);frame=np.zeros((1000,1000,3),np.uint8)
            for idx,(x,y) in enumerate([(100,250),(120,210),(140,170)]):overlay.update(frame,[ball(x,y)],stats,idx)
            self.assertEqual(stats.shots_attempted,0)
    def test_two_equally_likely_shooters_are_not_mixed(self):
        poses=[]
        for x in (100,400):
            pose=[(x,150,1)]*33
            for i,p in zip((12,14,16),[(x,100,1),(x,80,1),(x,50,1)]):pose[i]=p
            poses.append(pose)
        overlay=AnalysisOverlay({'pose':False,'angles':False})
        overlay.select_arm(poses,[{'class':4,'confidence':.8,'box':(0,0,200,300)},
                                 {'class':4,'confidence':.79,'box':(300,0,500,300)}],None,0)
        self.assertIsNone(overlay.arm)
    def test_existing_confidence_control_filters_boxes(self):
        settings={'pose':False,'angles':False,'hud':False,'trail':False}
        stats=GameStats(30);frame=np.zeros((100,100,3),np.uint8)
        overlay=AnalysisOverlay(settings,{0:.9});overlay.draw(frame,[ball(30,30,.2)],stats,0)
        self.assertFalse(frame.any())
        overlay=AnalysisOverlay(settings,{0:.15});overlay.draw(frame,[ball(30,30,.2)],stats,0)
        self.assertTrue(frame.any())
    def test_two_separate_releases_have_separate_records(self):
        pose=[(0,0,0)]*33
        for i,p in zip((12,14,16),[(100,200,1),(130,150,1),(140,100,1)]):pose[i]=p
        with patch('analysis_overlay.PoseDetector') as factory:
            factory.return_value.detect.return_value=[pose]
            overlay=AnalysisOverlay();stats=GameStats(20);frame=np.zeros((1000,1000,3),np.uint8)
            for start in (0,60):
                for i,(x,y) in enumerate([(140,100),(160,60),(180,20)]):overlay.update(frame,[ball(x,y)],stats,start+i)
            self.assertEqual(stats.shots_attempted,2);self.assertEqual(len(overlay.records),2)
            self.assertEqual([r['release_time'] for r in overlay.records],[0,3])

if __name__=='__main__':unittest.main()
