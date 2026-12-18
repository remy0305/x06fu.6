from pathlib import Path
from zipfile import ZipFile
from lxml import etree as E
import re,shutil

root=Path(__file__).resolve().parents[1]
path=root/'AI智慧投籃訓練系統_作品說明書.docx'
shutil.copy2(path,root/'qa/before-platform-wording.docx')
with ZipFile(path) as z:items=[(i,z.read(i.filename)) for i in z.infolist()]
ns={'w':'http://schemas.openxmlformats.org/wordprocessingml/2006/main'}
changed=[]
for info,data in items:
    if info.filename=='word/document.xml':
        xml=E.fromstring(data)
        for para in list(xml.findall('.//w:p',ns)):
            nodes=para.findall('.//w:t',ns);text=''.join(n.text or '' for n in nodes)
            if text.startswith('[1] sPappalard') or text=='https://github.com/sPappalard/SwishAI':
                para.getparent().remove(para);continue
            new=text
            if text.startswith('作品採用既有 SwishAI'):
                new='系統結合籃球物件偵測、連續球路分析與訓練紀錄管理，將影像中的球位置轉換為可查閱的出手與進球資訊。作品重點在手機端的應用整合，以及目標設定、影片核對與歷史比較等完整訓練流程；物件偵測採用 YOLO11n 模型。[2]'
            if text.startswith('本說明以 Android 1.5.1'):
                new='本說明以手機 App 1.5.1 版為範圍，主要測試裝置為 Samsung Galaxy A54。模型及必要資產安裝後，核心訓練流程可在本機運作，不要求雲端登入。目前以單一球員的投籃訓練為主，尚未提供多人同時投籃的歸屬判斷或球場出手位置圖。'
            if text.startswith('功能驗證日期為'):
                new='功能驗證日期為 2026 年 10 月 20 日，App 版本為 1.5.1，測試裝置為 Samsung Galaxy A54（SM-A5460）。驗證包含單元測試、安裝檔建置、程式靜態檢查、實機操作與影片編解碼；以下結果依既有測試紀錄彙整。[10]'
            new=new.replace('Android 手機','手機').replace('Android 個人投籃紀錄工具','手機個人投籃紀錄工具').replace('可操作的 Android App','可操作的手機 App').replace('不同 Android 裝置','不同手機裝置').replace('Android 自動表格','系統自動表格').replace('表 2. Android 1.5.1','表 2. App 1.5.1').replace('投籃訓練 Android 1.5.1 驗證','投籃訓練 App 1.5.1 驗證').replace('SwishAI 練球小島 1.4.0 驗證','投籃訓練 App 1.4.0 驗證')
            new=re.sub(r'\[(\d+)\]',lambda m:'['+str(int(m[1])-1)+']' if int(m[1])>=2 else m[0],new)
            if new!=text:
                assert nodes
                nodes[0].text=new
                for n in nodes[1:]:n.text=''
                changed.append((text[:45],new[:45]))
        content=E.tostring(xml,encoding='UTF-8',xml_declaration=True,standalone=True)
        assert b'SwishAI' not in content and b'Switchai' not in content
        data=content
    info_data=(info,data)
    if 'out' not in locals():out=[]
    out.append(info_data)
with ZipFile(path,'w') as z:
    for info,data in out:z.writestr(info,data)
with ZipFile(root/'qa/before-platform-wording.docx') as a,ZipFile(path) as b:
    assert [n for n in a.namelist() if a.read(n)!=b.read(n)]==['word/document.xml']
print('Revised paragraphs:',len(changed))
for a,b in changed:print(a,'=>',b)
