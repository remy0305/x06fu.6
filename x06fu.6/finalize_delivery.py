"""Record reproducible delivery evidence, without claiming device execution."""
from pathlib import Path
import hashlib, json, urllib.request, zipfile
import xml.etree.ElementTree as ET
import cv2

root = Path(__file__).resolve().parent
apk = root / 'mobile-android/dist/SwishAI-Android-debug.apk'
tests = ET.parse(root / 'mobile-android/app/build/test-results/testDebugUnitTest/TEST-com.swishai.mobile.AnalysisEngineTest.xml').getroot()
assert tests.attrib['tests'] == '21' and tests.attrib['failures'] == '0' and tests.attrib['errors'] == '0'
with zipfile.ZipFile(apk) as archive:
    embedded = archive.read('assets/basketball.onnx')
    assert embedded == (root / 'mobile-android/app/src/main/assets/basketball.onnx').read_bytes()
    assert 'assets/pose_landmarker_lite.task' in archive.namelist()
    assert any(name.startswith('lib/arm64-v8a/') for name in archive.namelist())
with urllib.request.urlopen('http://localhost:8000/health') as response:
    health = json.load(response)
with urllib.request.urlopen('http://localhost:5173') as response:
    assert response.status == 200
capture = cv2.VideoCapture(str(root / 'BE/processed/811a4ebd-8c9e-48a3-b4a8-0f0cb2ce92ec_processed.mp4'))
capture.set(cv2.CAP_PROP_POS_MSEC, 4600)
ok, frame = capture.read()
assert ok
cv2.imwrite(str(root / 'verified-pose-detail.jpg'), frame)
capture.release()
report = {
    'date': '2026-10-04', 'apk': str(apk), 'apk_bytes': apk.stat().st_size,
    'apk_sha256': hashlib.sha256(apk.read_bytes()).hexdigest(),
    'model_embedded_equals_verified_export': True,
    'android_jvm_tests': tests.attrib,
    'backend_health': health, 'frontend_http_status': 200,
    'android_device_tests_executed': False,
    'pending_device_checks': ['Camera permission/lifecycle', 'CameraX crop/rotation/mirror alignment', 'A54 inference latency and heat', 'MediaCodec recording and document export'],
    'cleanup': json.loads((root / 'cleanup-results.json').read_text(encoding='utf-8-sig')),
}
(root / 'delivery-verification.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
(apk.parent / 'SHA256.txt').write_text(report['apk_sha256'] + '  ' + apk.name + '\n', encoding='utf-8')
print(json.dumps({'apk_sha256': report['apk_sha256'], 'android_tests': tests.attrib['tests'], 'health': health}, ensure_ascii=False))
