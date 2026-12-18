from pathlib import Path
from zipfile import ZipFile
from lxml import etree as E
import shutil

root=Path(__file__).resolve().parents[1]
path=root/'AI智慧投籃訓練系統_作品說明書.docx'
backup=root/'qa/before-page-numbers.docx'
if not backup.exists():shutil.copy2(path,backup)
with ZipFile(path) as z:
    items=[(info,z.read(info.filename)) for info in z.infolist()]
ns='http://schemas.openxmlformats.org/wordprocessingml/2006/main'
def node(tag,**attrs):
    e=E.Element('{'+ns+'}'+tag)
    for k,v in attrs.items():e.set('{'+ns+'}'+k,v)
    return e
patched=[]
for info,data in items:
    if info.filename=='word/footer1.xml':
        f=E.fromstring(data)
        for child in list(f):f.remove(child)
        p=node('p');pp=node('pPr');pp.append(node('jc',val='center'))
        pp.append(node('spacing',before='0',after='0',line='280',lineRule='exact'))
        pp.append(node('snapToGrid',val='0'));p.append(pp)
        r=node('r');rp=node('rPr');rp.append(node('rFonts',ascii='Times New Roman',hAnsi='Times New Roman',eastAsia='標楷體'))
        rp.append(node('sz',val='24'));rp.append(node('color',val='000000'));r.append(rp)
        field=node('fldSimple',instr=' PAGE ');text=node('t');text.text='1';r.append(text);field.append(r);p.append(field);f.append(p)
        data=E.tostring(f,encoding='UTF-8',xml_declaration=True,standalone=True)
    patched.append((info,data))
with ZipFile(path,'w') as z:
    for info,data in patched:z.writestr(info,data)
with ZipFile(backup) as a,ZipFile(path) as b:
    changed=[n for n in a.namelist() if a.read(n)!=b.read(n)]
assert changed==['word/footer1.xml'],changed
print('Changed only:',changed)
