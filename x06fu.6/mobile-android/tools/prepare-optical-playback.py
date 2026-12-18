"""Create display-size copies preserving duration and frame rate; originals stay untouched."""
import json
import pathlib
import subprocess
import sys

source = pathlib.Path(sys.argv[1])
target = pathlib.Path(sys.argv[2])
target.mkdir(parents=True, exist_ok=True)
for video in sorted(source.glob('*.mp4')):
    output = target / video.name
    if output.exists():
        continue
    temporary = target / (video.stem + '.partial.mp4')
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(video), '-vf', 'scale=1280:720',
                    '-c:v', 'libx264', '-preset', 'ultrafast', '-crf', '15', '-an', str(temporary)], check=True)
    def probe(path):
        result = subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                                 'stream=nb_frames,avg_frame_rate:format=duration', '-of', 'json', str(path)],
                                check=True, capture_output=True, text=True)
        return json.loads(result.stdout)
    a, b = probe(video), probe(temporary)
    if (abs(float(a['format']['duration']) - float(b['format']['duration'])) > .1
            or a['streams'][0]['avg_frame_rate'] != b['streams'][0]['avg_frame_rate']
            or a['streams'][0].get('nb_frames') != b['streams'][0].get('nb_frames')):
        raise RuntimeError(f'Playback copy differs in timing: {video}')
    temporary.replace(output)
    print(video.name, flush=True)
