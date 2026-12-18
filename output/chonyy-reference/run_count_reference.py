"""Run original chonyy detector and counting rules without unavailable OpenPose.

The original code's pose-error fallback is used, so this is not a full original
pipeline comparison. Only trajectory plotting and unused Flask imports are disabled.
"""
import argparse
import contextlib
import io
import json
import os
import pathlib
import sys
import time
import types

root = pathlib.Path(__file__).resolve().parent
os.chdir(root)
sys.path.insert(0, str(root))
flask = types.ModuleType('flask')
for name in ('Flask', 'request', 'Response', 'jsonify', 'send_from_directory', 'abort'):
    setattr(flask, name, None)
sys.modules['flask'] = flask

import cv2
import numpy as np
import tensorflow.compat.v1 as tf
optimize = types.ModuleType('scipy.optimize')
optimize.curve_fit = None  # Only the disabled trajectory plot uses this import.
sys.modules['scipy.optimize'] = optimize
from src import utils

p = argparse.ArgumentParser()
p.add_argument('video')
p.add_argument('--limit-frames', type=int, default=0)
args = p.parse_args()
video = pathlib.Path(args.video).resolve()
cap = cv2.VideoCapture(str(video))
if not cap.isOpened():
    raise RuntimeError('Cannot open source video')
width, height = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)), int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
fps = cap.get(cv2.CAP_PROP_FPS)
trace = np.full((height, width, 3), 255, np.uint8)
previous = {'ball':np.array([0,0]), 'hoop':np.array([0,0,0,0]), 'hoop_height':0}
during = {'isShooting':False,'balls_during_shooting':[],'release_angle_list':[],'release_point':[]}
pose = {'ball_in_hand':False,'elbow_angle':370,'knee_angle':370,'ballInHand_frames':0,'elbow_angle_list':[],'knee_angle_list':[],'ballInHand_frames_list':[]}
shot = {'displayFrames':0,'release_displayFrames':0,'judgement':''}
utils.shooting_result.update(attempts=0,made=0,miss=0)
utils.trajectory_fit = lambda *a: None
class Datum:
    poseKeypoints = []
class NoPose:
    def emplaceAndPop(self, data):
        data[0].cvOutputData = data[0].cvInputData
datum, wrapper = Datum(), NoPose()
graph, tensor, boxes, scores, classes, num = utils.tensorflow_init()
events=[]; source_frames=0; processed=0; started=time.monotonic()
with tf.Session(graph=graph) as session:
    while True:
        ok, image = cap.read()
        if not ok:
            break
        source_frames += 1
        if args.limit_frames and source_frames > args.limit_frames:
            break
        if source_frames % 4:
            continue
        before=(utils.shooting_result['attempts'],utils.shooting_result['made'])
        with contextlib.redirect_stdout(io.StringIO()):
            _, trace = utils.detect_shot(image,trace,width,height,session,tensor,boxes,scores,classes,num,previous,during,shot,None,datum,wrapper,pose)
        processed+=1
        after=(utils.shooting_result['attempts'],utils.shooting_result['made'])
        if after!=before:
            events.append({'source_seconds':(source_frames-1)/fps,'attempts':after[0],'made':after[1]})
        if processed%20==0:
            print(f'processed={processed} source_seconds={(source_frames-1)/fps:.1f}',flush=True)
cap.release()
report={'video':str(video),'method':'Original TensorFlow graph and original counting logic; OpenPose unavailable, original pose-error fallback used; trajectory plotting disabled',
        'source_frames_read':source_frames,'processed_frames':processed,'sample_every_n_frames':4,'limit_frames':args.limit_frames,
        'attempts':utils.shooting_result['attempts'],'made':utils.shooting_result['made'],'miss':utils.shooting_result['miss'],
        'events':events,'elapsed_seconds':round(time.monotonic()-started,2)}
name=f'{video.stem}-full.json' if not args.limit_frames else f'{video.stem}-first-{args.limit_frames}-frames.json'
(root/name).write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=False),flush=True)
