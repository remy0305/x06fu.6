"""Export copies of existing weights; never train or replace production assets."""
import argparse, hashlib, json, pathlib, shutil
from ultralytics import YOLO

root=pathlib.Path(__file__).resolve().parents[1]
folder=root/'verification-a54/model-format-ab'
parser=argparse.ArgumentParser();parser.add_argument('format',choices=['tflite','ncnn']);args=parser.parse_args()
weights=folder/'models/yolo11n.pt'
source=root.parent/'train-4/weights/best.pt'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert sha(weights)==sha(source)
model=YOLO(weights)
assert len(model.names)==5
if args.format=='tflite':
    exported=pathlib.Path(model.export(format='saved_model',imgsz=416,batch=1,device='cpu',quantize=32,nms=False))
    files=list(exported.glob('*float32.tflite'));assert len(files)==1,files
    destination=folder/'models/basketball-fp32.tflite';shutil.copy2(files[0],destination)
else:
    # Windows application control blocks the optional host NCNN Python DLL.
    # PNNX is the actual exporter; Android NCNN is validated on the phone instead.
    from ultralytics.engine.exporter import Exporter
    def export_with_pnnx(self):
        import pnnx
        from ultralytics.utils import YAML
        output=pathlib.Path(str(self.file).replace(self.file.suffix,'_ncnn_model'));output.mkdir(parents=True,exist_ok=True)
        pnnx.export(self.model,inputs=self.im,fp16=False,device='cpu',
            ncnnparam=(output/'model.ncnn.param').as_posix(),ncnnbin=(output/'model.ncnn.bin').as_posix(),ncnnpy=(output/'model_ncnn.py').as_posix(),
            ptpath=(output/'model.pt').as_posix(),pnnxparam=(output/'model.pnnx.param').as_posix(),pnnxbin=(output/'model.pnnx.bin').as_posix(),
            pnnxpy=(output/'model_pnnx.py').as_posix(),pnnxonnx=(output/'model.pnnx.onnx').as_posix())
        YAML.save(output/'metadata.yaml',self.metadata)
        return str(output)
    Exporter.export_ncnn=export_with_pnnx
    exported=pathlib.Path(model.export(format='ncnn',imgsz=416,batch=1,device='cpu',quantize=32,nms=False))
    destination=exported
details={'format':args.format,'source_weight_sha256':sha(source),'input_size':416,'weights_retrained':False,
         'exported':str(destination),'files':{str(p.relative_to(folder)):sha(p) for p in ([destination] if destination.is_file() else list(destination.glob('model.ncnn.*'))) }}
(folder/f'export-{args.format}.json').write_text(json.dumps(details,indent=2),encoding='utf-8')
print(json.dumps(details,indent=2))
