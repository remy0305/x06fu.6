from pathlib import Path
from copy import deepcopy
from zipfile import ZipFile,ZIP_DEFLATED
import shutil
from PIL import Image,ImageDraw,ImageFont
from docx import Document
from docx.shared import Inches,Pt,RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.table import Table

root=Path(__file__).resolve().parents[1];qa=root/'qa'
target=root/'AI智慧投籃訓練系統_作品說明書.docx'
backup=qa/'before-competition-revision.docx'
if not backup.exists():shutil.copy2(target,backup)
with ZipFile(backup) as z:original={n:z.read(n) for n in z.namelist()}
doc=Document(backup)

def fmt(run,bold=False):
    run.font.name='Times New Roman';run.font.size=Pt(12);run.font.bold=bold;run.font.color.rgb=RGBColor(0,0,0)
    fonts=run._element.get_or_add_rPr().get_or_add_rFonts();fonts.set(qn('w:eastAsia'),'標楷體')
def replace(para,text):
    bold=any(r.bold for r in para.runs);para.clear();fmt(para.add_run(text),bold)
def add(cell,text,bold=False,center=False,keep=False):
    p=cell.add_paragraph();p.alignment=WD_ALIGN_PARAGRAPH.CENTER if center else WD_ALIGN_PARAGRAPH.LEFT
    p.paragraph_format.line_spacing=Pt(17);p.paragraph_format.space_after=Pt(3);p.paragraph_format.keep_with_next=keep
    snap=OxmlElement('w:snapToGrid');snap.set(qn('w:val'),'0');p._p.get_or_add_pPr().append(snap)
    fmt(p.add_run(text),bold);return p

# Draw observed positions of the same ball; straight dashed segments indicate order only.
im=Image.new('RGB',(1600,870),'white');d=ImageDraw.Draw(im)
font=ImageFont.truetype('C:/Windows/Fonts/kaiu.ttf',40)
small=ImageFont.truetype('C:/Windows/Fonts/kaiu.ttf',33)
num=ImageFont.truetype('C:/Windows/Fonts/times.ttf',31)
for k,(title,desc) in enumerate([
    ('近框上升  3 點','朝框上升，逐漸減速'),
    ('完整拋物線  4 點','先往上飛，上升逐漸變慢'),
    ('框上下降  3 點','前兩點在框上，持續下降')]):
    y=k*280
    d.text((25,y+36),title,font=font,fill='black')
    d.text((25,y+100),desc,font=small,fill='black')
    d.text((25,y+155),'→ 確認一次出手',font=small,fill='black')
    hx=1445;hy=y+150
    d.ellipse((hx-70,hy-7,hx+70,hy+7),outline='black',width=4)
    d.line([(hx-65,hy+6),(hx-42,hy+90),(hx+42,hy+90),(hx+65,hy+6)],fill='black',width=3)
    d.line([(hx+72,hy),(hx+106,hy),(hx+106,hy-85)],fill='black',width=4)
    if k==0:points=[(850,y+215),(1100,y+135),(1360,y+90)]
    elif k==1:points=[(590,y+230),(840,y+130),(1090,y+70),(1340,y+45)]
    else:points=[(1390,y+35),(1410,y+80),(1445,y+143)]
    for a,b in zip(points,points[1:]):
        for j in range(0,20,2):
            t=j/20;s=(j+1)/20
            d.line((a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,a[0]+(b[0]-a[0])*s,a[1]+(b[1]-a[1])*s),fill='#777777',width=3)
    for j,(x,by) in enumerate(points,1):
        d.ellipse((x-22,by-22,x+22,by+22),fill='white',outline='#cf232b',width=5)
        d.text((x,by),str(j),font=num,anchor='mm',fill='black')
diagram=qa/'no-arm-shot-paths.png';im.save(diagram)

tables=list(doc.tables)
# Remove the entire requested subsection, including its two body paragraphs.
c=tables[1].rows[0].cells[0]
remove=False
for p in list(c.paragraphs):
    if p.text.startswith('2.4 '):remove=True
    if remove:p._p.getparent().remove(p._p)

# Split the shot and basket explanation so the new figure can remain beside its text.
shot_table=tables[3];shot_cell=shot_table.rows[0].cells[0]
cloned=deepcopy(shot_table._tbl);new_table=Table(cloned,doc._body);new_cell=new_table.rows[0].cells[0]
for x in list(new_cell._tc):
    if x.tag!=qn('w:tcPr'):new_cell._tc.remove(x)
move=False
for p in list(shot_cell.paragraphs):
    if p.text.startswith('3.4 '):move=True
    if move:new_cell._tc.append(p._p)
separator=deepcopy(shot_table._tbl.getnext());shot_table._tbl.addnext(separator);separator.addnext(cloned)

for p in shot_cell.paragraphs:
    if p.text.startswith('圖 2 中'):
        replace(p,'圖 2 中的紅色圓圈代表同一顆球在不同時間的位置。系統先確認肩膀上方、靠近手腕的持球點，再觀察兩個離手後持續上升且朝籃框方向移動的球位置，即可確認出手。')
    if p.text.startswith('未取得可靠手臂時'):
        replace(p,'未取得可靠手臂時，系統仍可依連續球路判斷出手，包含近框上升、完整拋物線及框上下降三種方式，如圖 3 所示。此設計讓投籃判斷可運用不同階段的球路資訊。')
para=add(shot_cell,'',center=True,keep=True);para.paragraph_format.line_spacing=1
r=para.add_run();r.add_picture(str(diagram),width=Inches(6.05))
r._r.find('.//'+qn('wp:docPr')).set('descr','未取得可靠手臂時，以近框上升三點、完整拋物線四點或框上下降三點確認出手')
add(shot_cell,'圖 3. 未取得可靠手臂時的三種球路判斷',center=True)
add(shot_cell,'數字表示觀測先後，紅圈為同一顆球的位置。各路徑另檢查時間、方向、高度與連續性；三種方式任一成立，即可確認一次出手，並透過追蹤鎖定避免重複計數。')

for p in new_cell.paragraphs:
    if p.text.startswith('3.4 '):replace(p,'3.4 進球判斷與計數整合')
    elif p.text.startswith('圖 3.'):replace(p,p.text.replace('圖 3.','圖 4.'))
    elif p.text.startswith('前後觀測可插值'):
        replace(p,'系統會以球的前後位置檢查是否穿越判斷線，不必每條線上都剛好拍到球。球從框旁落下或入框後向上反彈，會依軌跡判斷；資訊不足時則等待後續觀測，讓每次進球都有連續影像依據。')
add(new_cell,'出手與進球採分開確認的設計：前段球路可先建立出手紀錄，後段穿框證據再更新進球結果；即使前段未拍到離手，只要後續完整觀察到穿框，也能補記一次出手及進球，銜接同一輪訓練統計。')
add(new_cell,'每次飛行都有追蹤狀態與計數間隔，避免將同一顆球在多個影格中的位置重複計算。近框短球路後續取得完整拋物線時，也會更新同一筆紀錄，使出手數、進球數與命中率維持一致。')
add(new_cell,'即時結果會連動訓練目標與達標提醒；達標後可繼續加練，系統保留首次達標的時間與成績分界，協助使用者同時掌握目標完成情形與加練成果。')

replacements={
'本作品為 手機投籃訓練 App':'本作品是一款結合 AI 影像辨識的手機投籃訓練 App，透過相機辨識籃球與籃框，依連續球路記錄出手，並在確認球由上往下穿框後計入進球。系統整合多球員管理、訓練目標、即時統計、歷史比較及影片回放，將個人練習轉為可追蹤的訓練紀錄。使用者可設定出手數、進球數或時間目標，達標後繼續加練，並查看不同日期與輪次的成果。訓練影片保留球路與當下統計，結束後可另存手機相簿，方便回顧與核對。核心分析與資料儲存皆在手機本機執行，不需雲端帳號或額外計數設備。本作品以「自動記錄、目標訓練、影片核對」為核心，協助使用者減少手動計數及資料整理的負擔，建立持續練習與成果回顧的完整流程。',
'系統提供的是訓練紀錄輔助':'透過即時計數與歷史紀錄，使用者可在練習當下掌握進度，並於訓練後回顧表現。影片回放與成績編輯相互搭配，讓訓練資料具備核對依據，也更方便延續下一次練習。',
'需要觀察姿勢時':'需要觀察投籃姿勢時，可啟用 MediaPipe Pose 骨架與角度顯示，呈現肩膀、手肘及手腕之間的動作關係，作為影片回顧與動作討論的輔助資訊。[5]',
'圖 1 為 1.5.1':'圖 1 為手機實機操作畫面，展示球員選擇、當日合計與訓練入口。右圖成績為功能測試資料，用於展示統計呈現方式。',
'使用者核對影片後':'使用者核對影片後，可編輯整輪出手、進球、日期、球員及備註，系統同步更新每日合計及歷史比較，並檢查進球不得大於出手。原始影片保留當時顯示內容，方便前後對照；刪除的球員或紀錄則先移入垃圾桶，30 天內可還原，兼顧資料整理與誤刪復原。',
'錄影保存球路':'錄影保留球路與即時統計，採 H.264 MP4 格式及固定 540×720 畫布，最高接收頻率設定為 8 FPS。AI 分析與錄影採不同工作流程，各自保留最新待處理影格，減少影格排隊。圖 5 展示訓練影片可直接在手機相簿播放，方便課後回顧及成果展示。',
'影片完成封裝後':'影片完成處理後，另存至手機相簿的「投籃訓練」資料夾。App 內保留原始影片供歷史紀錄回放，相簿副本則可獨立檢視；即使整理或刪除 App 內的紀錄，已另存相簿的影片仍會保留，讓訓練成果更方便管理與分享。',
'本作品定位為 手機個人投籃紀錄工具':'本作品以手機個人投籃紀錄為定位，服務自主練球者、校園社團及教學示範需求。相較於分散使用計數器、筆記與相機，本作品將計數、目標、歷史及影片整合在同一套操作流程，強調日常可取得的設備與可回顧的訓練紀錄。以下與 HomeCourt、Dribbleup 進行功能及應用定位比較。',
'HomeCourt 的功能與設備描述':'表 1 依 HomeCourt 官方首頁與 FAQ，以及 Dribbleup 官方產品頁彙整。比較重點為功能與使用情境，查閱日期為 2026 年 10 月 21 日。[6][7][8]',
'人工紀錄的設備需求低':'人工紀錄需自行記住次數或另外填寫表格，訓練後也常須重新整理。本作品以自動計數搭配即時顯示，讓使用者專注練習；結束後即可查閱成績與影片，減少在不同工具間切換及彙整資料的步驟。',
'作品特色在於本機分析':'作品特色在於手機本機分析、同機多球員管理，以及可回放、可編輯的訓練紀錄。一般籃球與手機即可組成使用情境，不需額外的球體感測配件；社團可輪流選擇球員訓練，教學時則能結合影片與統計討論表現。後續可依教練及使用者需求，延伸紀錄彙整與備份功能。',
'首次完整執行 25 項':'實機驗證涵蓋相簿輸出、資料庫升級、球員刪除與還原、影片編解碼及相機操作等流程。測試樣本調整與重跑後，25 個不同檢查項目均完成驗證，其中資料庫與指定球員紀錄的 13 項重驗皆通過，確認相關流程與資料保留機制。[9]',
'5.2 真實影片觀察與效能界線':'5.2 實際影片與執行表現',
'既有第 30 輪球場影片':'實際球場訓練已能產生含球路標示與即時統計的影片，並在手機相簿回放。約 179 秒的訓練影片展示球場拍攝、辨識標示、計時與成果儲存可銜接完成，使用者可依影片核對成績，作為訓練回顧與後續分析的依據。',
'沿用架構的 1.4.0':'既有短片測試的平均錄影速率約為 6.62 FPS，分析短時取樣約為 6.3～8.3 FPS，顯示相機分析、統計與錄影可在手機端並行。上述為特定裝置及測試條件的結果，可作為後續效能調整的參考。[10]',
'5.3 後續辨識評估方法':'5.3 持續精進方向',
'後續應逐球人工標記':'目前實拍仍有部分漏算，尚未完成逐球人工標註的準確率評估。後續將依拍攝角度、距離與遮擋情形建立測試資料，分別檢查出手與進球結果，持續提升不同球場情境下的辨識表現。',
'目前功能與資料保存已有':'本作品的應用價值在於把「練習當下的進度」與「練習後的回顧」串接起來，讓使用者能從單次投籃延伸到整輪、整日及不同日期的成果比較。結合手機本機處理與影片儲存，提供一套兼顧即時回饋及後續查閱的訓練工具。',
'6.2 辨識改善建議':'6.2 技術精進方向',
'優先建立逐球人工真值':'後續將擴充不同距離、角度及光線的逐球標註資料，持續調整球路追蹤與穿框判斷，並以相同測試片段比較改版前後的結果，讓效能改善具有可追蹤的依據。',
'判斷條件應兼顧漏算與誤算':'在模型與判斷規則的整合上，將兼顧小球辨識、球路連續性與重複計數控制，並依測試結果決定資料補強及模型微調方向，逐步拓展適用的拍攝情境。',
'6.3 使用與系統改善建議':'6.3 應用發展方向',
'後續可加強手機擺放提示':'應用面可進一步優化手機擺放提示、訓練目標及成果呈現，擴充不同手機的實機驗證，並量測長時間使用的溫度、耗電與儲存需求，提升日常使用的便利性。',
'待核心辨識穩定後':'未來亦可依社團及教練需求，評估跨裝置備份、訓練紀錄彙整與逐球影片標記，協助將個人練習成果整理成可討論、可比較的教學資料。透過持續的使用者回饋，讓系統更貼近校園與自主訓練情境。'
}

def walk(container):
    for p in container.paragraphs:yield p
    for t in container.tables:
        seen=set()
        for row in t.rows:
            for c in row.cells:
                if id(c._tc) in seen:continue
                seen.add(id(c._tc));yield from walk(c)
for p in list(walk(doc)):
    text=p.text
    for prefix,new in replacements.items():
        if text.startswith(prefix):replace(p,new);break
    if p.text.startswith('圖 4. 手機相簿'):replace(p,p.text.replace('圖 4.','圖 5.'))
    text=p.text
    # Taiwanese terms for recorded video and stored data.
    new=text.replace('影片保存','影片儲存').replace('錄影保存','錄影儲存').replace('SQLite 保存','SQLite 儲存').replace('每輪保存','每輪記錄').replace('依球員保存','依球員儲存').replace('保存命中率','記錄命中率').replace('並保存附有','並儲存附有').replace('資料保存','資料儲存').replace('系統同時保存當下影片','系統同時儲存當下影片')
    if new!=text:replace(p,new)

# Recast comparison as complementary strengths rather than an untested ranking.
comparison=doc.tables[6].rows[0].cells[0].tables[0]
for c,txt in zip(comparison.rows[-1].cells,['應用特色','本機分析、目標訓練、影片核對','互動訓練與即時分析','課程帶領與控球練習']):
    replace(c.paragraphs[0],txt)
result_table=doc.tables[7].rows[0].cells[0].tables[0]
last=result_table.rows[-1]
if last.cells[0].text=='真實投籃準確率':last._tr.getparent().remove(last._tr)
for row in result_table.rows:
    if row.cells[0].text=='建置與 lint':
        replace(row.cells[1].paragraphs[0],'安裝檔建置成功；靜態檢查無錯誤')
        replace(row.cells[2].paragraphs[0],'可產生安裝檔並完成後續實機驗證')
    if row.cells[0].text=='實機檢查':replace(row.cells[1].paragraphs[0],'25 個不同項目最終通過（含重驗）')

doc.save(target)
with ZipFile(target) as z:created={n:z.read(n) for n in z.namelist()}
mutable={'word/document.xml','word/_rels/document.xml.rels','[Content_Types].xml'}
for n,data in original.items():
    if n not in mutable:created[n]=data
with ZipFile(target,'w',ZIP_DEFLATED) as z:
    for n,data in created.items():z.writestr(n,data)
text=''.join(p.text for p in walk(doc))
assert '2.4 開發範圍' not in text and 'SwishAI' not in text
assert '影片保存' not in text and '圖 3. 未取得可靠手臂時' in text
print('Top-level tables',len(doc.tables),'Images',len(doc.inline_shapes))
print(target)
