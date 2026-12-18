"""Confirm a downward path through the hoop, including unseen shooters."""
from collections import deque


class BasketTrajectory:
    MAX_BALL_GAP = 1.0
    APPROACH_WINDOW = 1.2
    def __init__(self):
        self.hoop = None
        self.hoop_seen = -100.0
        self.path = deque(maxlen=12)
        self.approach = None
        self.crossed = False
        self.shot_id = None
        self.state = 'IDLE'
        self.result = None
        self.reason = ''
        self.conditions = {}
        self.values = {}
        self.transitions = deque(maxlen=16)
        self.center_crossed = False
        self.exit_crossed = False
        self.finished_at = -100.0

    def transition(self, state, seconds):
        if self.state != state:
            self.state = state
            self.transitions.append((round(seconds, 3), state))

    def fail(self, reason, seconds, result='MISS'):
        self.result, self.reason = result, reason
        self.finished_at = seconds
        self.transition(result, seconds)
        self.approach = None

    def debug_lines(self):
        self.conditions.update({'Ball crossed entry line':self.crossed,'Ball crossed center line':self.center_crossed,'Ball crossed exit line':self.exit_crossed})
        lines = [f'Shot State: {self.state}', f'Shot Result: {self.result or "PENDING"}', self.reason]
        lines += [f'{k}: {"YES" if v else "NO"}' for k, v in self.conditions.items()]
        lines += [f'{k}: {v:.1f}' if v is not None else f'{k}: --' for k, v in self.values.items()]
        lines += [f'{t:.2f}s {s}' for t,s in list(self.transitions)[-7:]]
        return [line for line in lines if line]

    def reset_path(self):
        self.path.clear()
        self.approach = None
        self.crossed = False
        self.center_crossed = self.exit_crossed = False

    def update(self, detections, seconds, shot_id, shot_open, hoop_threshold, allow_unobserved_shot=False):
        self.conditions = {'Ball detected': any(d['class']==0 and d['confidence']>=.05 for d in detections),
            'Basket detected': any(d['class']==3 and d['confidence']>=min(hoop_threshold,.5) for d in detections),
            'Ball moving downward': False, 'Ball above hoop': False, 'Ball inside hoop X range': False,
            'Ball crossed entry line': self.crossed, 'Ball crossed center line': self.center_crossed,
            'Ball crossed exit line': self.exit_crossed}
        self.values = {}
        # Prefer the largest hoop, then keep that hoop rather than switching
        # to a distant court. Smooth box jitter; expire a missing hoop.
        hoops = [d for d in detections if d['class'] == 3 and d['confidence'] >= min(hoop_threshold, 0.5)]
        if hoops:
            if self.hoop is not None and seconds - self.hoop_seen < 1:
                hx = (self.hoop[0] + self.hoop[2]) / 2
                hy = (self.hoop[1] + self.hoop[3]) / 2
                width = self.hoop[2] - self.hoop[0]
                hoops = [d for d in hoops if abs((d['box'][0]+d['box'][2])/2-hx) < width
                         and abs((d['box'][1]+d['box'][3])/2-hy) < width] or []
            if hoops:
                box = max(hoops, key=lambda d: (d['box'][2]-d['box'][0])*(d['box'][3]-d['box'][1])*d['confidence'])['box']
                reacquired = self.hoop is None or seconds-self.hoop_seen >= 1
                if reacquired:
                    if self.approach:
                        self.fail('UNKNOWN: Basket tracking interrupted', seconds, 'UNKNOWN')
                    self.reset_path()
                self.hoop = tuple(box) if reacquired else tuple(0.8*a + 0.2*b for a, b in zip(self.hoop, box))
                self.hoop_seen = seconds
        if shot_id != self.shot_id:
            # A confirmed unobserved make can allocate its ID on the next frame.
            if self.result != 'MADE' or seconds-self.finished_at > .5:
                self.reset_path()
            self.shot_id = shot_id
        if (not shot_open and not allow_unobserved_shot) or self.hoop is None or seconds - self.hoop_seen > 1:
            if self.approach:
                self.fail('UNKNOWN: Basket tracking lost', seconds, 'UNKNOWN')
            self.reset_path()
            return None

        x1, y1, x2, y2 = self.hoop
        width, height = x2-x1, y2-y1
        cx, plane = (x1+x2)/2, y1 - 0.1*height
        center, exit_line = y1 + .5*height, y2 + .1*height
        self.values.update({'Hoop X1':x1,'Hoop Y1':y1,'Hoop X2':x2,'Hoop Y2':y2})
        candidates = []
        for d in detections:
            if d['class'] != 0 or d['confidence'] < 0.05:
                continue
            bx1, by1, bx2, by2 = d['box']
            x, y = (bx1+bx2)/2, (by1+by2)/2
            if abs(x-cx) < 1.5*width and y1-2*height < y < y2+2*height:
                candidates.append((x, y, d['confidence']))
        if not candidates:
            if self.path and seconds-self.path[-1][0] > self.MAX_BALL_GAP:
                if self.approach: self.fail('UNKNOWN: Ball tracking lost before exit', seconds, 'UNKNOWN')
                self.reset_path()
            return None
        previous = self.path[-1] if self.path and seconds-self.path[-1][0] <= self.MAX_BALL_GAP else None
        if previous:
            x, y, _ = min(candidates, key=lambda p: (p[0]-previous[1])**2+(p[1]-previous[2])**2)
        else:
            self.reset_path()
            x, y, _ = max(candidates, key=lambda p: p[2])
        self.values.update({'Ball X':x,'Ball Y':y,'Previous Ball X':previous[1] if previous else None,
            'Previous Ball Y':previous[2] if previous else None,
            'Velocity X':(x-previous[1])/(seconds-previous[0]) if previous and seconds>previous[0] else None,
            'Velocity Y':(y-previous[2])/(seconds-previous[0]) if previous and seconds>previous[0] else None,
            'Relative X':(x-cx)/max(width,1),'Relative Y':(y-center)/max(height,1)})
        downward = previous is not None and y > previous[2]
        inside = abs(x-cx)<=.55*width
        self.conditions.update({'Ball moving downward':downward,'Ball above hoop':y<plane,'Ball inside hoop X range':inside})
        if self.result and seconds-self.finished_at<.5: return None
        if self.result:
            self.result=None;self.reason='';self.transitions.clear();self.reset_path();previous=None
        self.transition('BALL_DETECTED' if self.approach is None else self.state, seconds)
        if self.crossed and previous and y < previous[2]-.2*height:
            self.fail('MISS: Ball bounced upward before crossing exit line',seconds)
            return None
        self.path.append((seconds, x, y))
        # A descending ball may approach from the side and then disappear
        # against the backboard. Keep its last point above the rim.
        if y < plane-0.08*height:
            self.approach = (seconds, x, y)
            self.crossed = False
            self.center_crossed = self.exit_crossed = False
            self.transition('ABOVE_HOOP', seconds)
        if self.approach is None:
            return None
        if seconds-self.approach[0] > self.APPROACH_WINDOW:
            self.fail('UNKNOWN: Incomplete crossing timed out', seconds, 'UNKNOWN')
            return None
        downward = previous is not None and y > previous[2]
        if not self.crossed and y > plane and downward:
            _, ax, ay = self.approach
            crossing_x = ax + (x-ax)*(plane-ay)/(y-ay)
            if abs(crossing_x-cx) <= 0.55*width:
                self.crossed = True
                self.transition('ENTERING_HOOP', seconds)
            else:
                self.fail('MISS: Ball did not cross entry inside scoring zone',seconds)
                return None
        # Permit modest sideways drift as the ball leaves the net. Entry
        # still has to cross the rim, rather than just fall beside it.
        exit_inside = inside
        if self.crossed and not exit_inside:
            self.fail('MISS: Ball left scoring zone before crossing exit line',seconds)
            return None
        if self.crossed and previous and previous[2]<=center<y and downward:
            crossing_x=previous[1]+(x-previous[1])*(center-previous[2])/(y-previous[2])
            if abs(crossing_x-cx)<=.55*width:
                self.center_crossed=True;self.transition('INSIDE_HOOP',seconds)
        if self.center_crossed and previous and previous[2]<=exit_line<y and downward:
            crossing_x=previous[1]+(x-previous[1])*(exit_line-previous[2])/(y-previous[2])
            self.exit_crossed=abs(crossing_x-cx)<=.55*width
            if self.exit_crossed:self.transition('BELOW_HOOP',seconds)
        self.conditions.update({'Ball crossed entry line':self.crossed,'Ball crossed center line':self.center_crossed,'Ball crossed exit line':self.exit_crossed})
        if self.crossed and self.center_crossed and self.exit_crossed and len(self.path) >= 3:
            position = (int(cx), int(plane))
            self.result='MADE';self.reason='Above > Entry > Center > Exit (downward)';self.finished_at=seconds
            self.transition('MADE',seconds);self.approach=None
            return position
        return None
