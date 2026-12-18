from pathlib import Path
from zipfile import ZipFile
from lxml import etree as E
import shutil

p=Path(__file__).resolve().parents[1]/'AI智慧投籃訓練系統_作品說明書.docx'
shutil.copy2(p,p.parent/'qa/before-final-wording.docx')
with ZipFile(p) as z:items=[(i,z.read(i.filename)) for i in z.infolist()]
old='目前實拍仍有部分漏算，尚未完成逐球人工標註的準確率評估。'
ns={'w':'http://schemas.openxmlformats.org/wordprocessingml/2006/main'}
out=[];count=0
for info,data in items:
    if info.filename=='word/document.xml':
        x=E.fromstring(data)
        for t in x.findall('.//w:t',ns):
            if old in (t.text or ''):
                t.text=t.text.replace(old,'');count+=1
        data=E.tostring(x,encoding='UTF-8',xml_declaration=True,standalone=True)
    out.append((info,data))
assert count==1
with ZipFile(p,'w') as z:
    for info,data in out:z.writestr(info,data)
print('Removed the shortcoming sentence; kept future development content.')
