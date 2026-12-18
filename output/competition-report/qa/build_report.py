from pathlib import Path
from copy import deepcopy
import hashlib, json
from PIL import Image, ImageDraw, ImageFont
from docx import Document
from docx.shared import Pt, Inches, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.style import WD_STYLE_TYPE
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.table import Table

ROOT=Path(__file__).resolve().parents[3]
OUT=ROOT/'output/competition-report'
QA=OUT/'qa'
APP=ROOT/'x06fu.6/mobile-android'
REF=QA/'reference.docx'
FINAL=OUT/'AI智慧投籃訓練系統_作品說明書.docx'
assert hashlib.sha256(REF.read_bytes()).hexdigest()==json.loads((QA/'template-parts.json').read_text())['reference_sha256']

# Existing screenshots are reproduced without changing application content.
def montage(paths,name):
    ims=[]
    for p in paths:
        im=Image.open(p).convert('RGB'); im.thumbnail((640,1250)); ims.append(im)
    canvas=Image.new('RGB',(sum(x.width for x in ims)+40*(len(ims)-1),max(x.height for x in ims)), 'white')
    x=0
    for im in ims:canvas.paste(im,(x,0));x+=im.width+40
    canvas.save(QA/name)
    return QA/name

ui=montage([APP/'verification-1.5.1/final-home.png',APP/'verification-1.5.1/island-player.png'], 'ui-pair.png')
font=ImageFont.truetype('C:/Windows/Fonts/kaiu.ttf',34)
small=ImageFont.truetype('C:/Windows/Fonts/kaiu.ttf',29)
def diagram(kind):
    im=Image.new('RGB',(1500,440),'white');d=ImageDraw.Draw(im)
    if kind=='release':
        for i,x in enumerate([115,480,845,1210]):
            d.ellipse((x-23,157,x+23,203),outline='black',width=4)
            d.line([(x,203),(x,314),(x-26,392)],fill='black',width=4)
            d.line([(x,314),(x+27,392)],fill='black',width=4)
            if i==0:
                d.line([(x,225),(x+38,270),(x+72,252)],fill='black',width=4);ball=(x+85,247)
            else:
                d.line([(x,225),(x+47,180),(x+74,125)],fill='black',width=4)
                ball=(x+78+(i-1)*12,110-(i-1)*35)
            bx,by=ball;d.ellipse((bx-22,by-22,bx+22,by+22),outline='#cf232b',width=5)
            d.text((x-62,405),['準備持球','抬球靠近手','離手上升一','離手上升二'][i],font=small,fill='black')
            if i<3:d.text((x+192,230),'→',font=font,fill='black')
        d.text((70,15),'看見持球，再看見兩個往上離手點，才確認出手',font=font,fill='black')
    else:
        for i,cx in enumerate([250,750,1250]):
            d.text((cx-130,15),['一 先看到框上球','二 往下穿過框內','三 穿過出框線'][i],font=font,fill='black')
            d.ellipse((cx-100,155,cx+100,180),outline='black',width=4)
            d.line([(cx-95,177),(cx-62,325),(cx+62,325),(cx+95,177)],fill='black',width=3)
            d.line([(cx+103,165),(cx+143,165),(cx+143,100)],fill='black',width=4)
            for y in [165,245,315]:
                for x in range(cx-130,cx+131,18):d.line((x,y,x+8,y),fill='#777777',width=2)
            by=[102,250,370][i]
            d.ellipse((cx-22,by-22,cx+22,by+22),outline='#cf232b',width=5)
            d.text((cx-95,402),['仍在等待','繼續觀察','確認進球加一'][i],font=small,fill='black')
    p=QA/f'{kind}.png';im.save(p);return p
release_img=diagram('release'); scoring_img=diagram('score')

doc=Document(REF)
source_table=doc.tables[0]
source_template=deepcopy(source_table._tbl)
source_body=deepcopy(source_table.rows[1]._tr)
for p in doc.paragraphs[:3]:
    for r in p.runs:r.font.underline=False

def setfont(run,bold=False):
    run.font.name='Times New Roman';run.font.size=Pt(12);run.font.bold=bold;run.font.color.rgb=RGBColor(0,0,0)
    run.font.underline=False
    f=run._element.get_or_add_rPr().get_or_add_rFonts()
    for k in ['ascii','hAnsi','cs']:f.set(qn('w:'+k),'Times New Roman')
    f.set(qn('w:eastAsia'),'標楷體')
    for k in ['asciiTheme','hAnsiTheme','eastAsiaTheme','cstheme']:
        f.attrib.pop(qn('w:'+k),None)

for p in doc.paragraphs:
    for r in p.runs:setfont(r, bool(r.bold))
    p.paragraph_format.line_spacing=Pt(18)
    p.paragraph_format.space_after=Pt(6)
for name in ['Normal','Title','Heading 1','Heading 2','Caption']:
    if name not in doc.styles:doc.styles.add_style(name,WD_STYLE_TYPE.PARAGRAPH)
    st=doc.styles[name];st.font.name='Times New Roman';st.font.size=Pt(12);st.font.color.rgb=RGBColor(0,0,0)
    st.element.get_or_add_rPr().get_or_add_rFonts().set(qn('w:eastAsia'),'標楷體')
doc.paragraphs[2].style=doc.styles['Title']

def clear_cell(cell):
    for child in list(cell._tc):
        if child.tag!=qn('w:tcPr'):cell._tc.remove(child)
    cell.add_paragraph()
    cell.vertical_alignment=WD_CELL_VERTICAL_ALIGNMENT.TOP
    pr=cell._tc.get_or_add_tcPr();m=pr.find(qn('w:tcMar'))
    if m is None:m=OxmlElement('w:tcMar');pr.append(m)
    for side,val in [('top',90),('bottom',90),('left',110),('right',110)]:
        node=OxmlElement('w:'+side);node.set(qn('w:w'),str(val));node.set(qn('w:type'),'dxa');m.append(node)

def relax(table):
    for row in table.rows:
        trpr=row._tr.get_or_add_trPr()
        for child in list(trpr):
            if child.tag in [qn('w:trHeight'),qn('w:cantSplit')]:trpr.remove(child)
    table.autofit=False

relax(source_table)
for cell in source_table.rows[0].cells:
    for p in cell.paragraphs:
        p.paragraph_format.line_spacing=Pt(18)
        for r in p.runs:setfont(r)
cell=source_table.rows[1].cells[0];clear_cell(cell)
anchor=source_table._tbl
pages=[]
def page(first=False):
    global cell,anchor
    if not first:
        p=OxmlElement('w:p');pp=OxmlElement('w:pPr');pb=OxmlElement('w:pageBreakBefore');pp.append(pb)
        sp=OxmlElement('w:spacing');sp.set(qn('w:before'),'0');sp.set(qn('w:after'),'0');sp.set(qn('w:line'),'20');sp.set(qn('w:lineRule'),'exact');pp.append(sp)
        snap=OxmlElement('w:snapToGrid');snap.set(qn('w:val'),'0');pp.append(snap);p.append(pp);anchor.addnext(p)
        tbl=deepcopy(source_template)
        for row in list(tbl.findall(qn('w:tr'))):tbl.remove(row)
        tbl.append(deepcopy(source_body));p.addnext(tbl);anchor=tbl
        t=Table(tbl,doc._body);relax(t);cell=t.rows[0].cells[0];clear_cell(cell)
    pages.append(cell)

def p(text='',bold=False,center=False,keep=False,style=None):
    para=cell.paragraphs[0] if len(cell.paragraphs)==1 and not cell.paragraphs[0].text and len(cell.paragraphs[0]._p)==0 else cell.add_paragraph()
    if style:para.style=style
    para.alignment=WD_ALIGN_PARAGRAPH.CENTER if center else WD_ALIGN_PARAGRAPH.LEFT
    pf=para.paragraph_format;pf.line_spacing=Pt(17);pf.space_before=Pt(0);pf.space_after=Pt(3);pf.keep_with_next=keep;pf.widow_control=True
    snap=OxmlElement('w:snapToGrid');snap.set(qn('w:val'),'0');para._p.get_or_add_pPr().append(snap)
    setfont(para.add_run(text),bold)
    return para
def h(text):return p(text,True,keep=True,style='Heading 1')
def sub(text):return p(text,True,keep=True,style='Heading 2')
def picture(path,width,caption):
    para=p(center=True,keep=True);para.paragraph_format.line_spacing=1
    run=para.add_run();run.add_picture(str(path),width=Inches(width))
    drawing=run._r.find('.//'+qn('wp:docPr'))
    if drawing is not None:drawing.set('descr',caption)
    p(caption,center=True)
def table(headers,rows,widths,caption):
    p(caption,center=True,keep=True)
    t=cell.add_table(rows=1,cols=len(headers));t.autofit=False
    for i,w in enumerate(widths):t.columns[i].width=Inches(w)
    for c,txt in zip(t.rows[0].cells,headers):c.text=txt
    for values in rows:
        cells=t.add_row().cells
        for c,txt in zip(cells,values):c.text=txt
    for ri,row in enumerate(t.rows):
        for i,c in enumerate(row.cells):
            c.width=Inches(widths[i]);c.vertical_alignment=WD_CELL_VERTICAL_ALIGNMENT.CENTER
            pr=c._tc.get_or_add_tcPr();b=OxmlElement('w:tcBorders')
            for side in ['top','bottom','left','right']:
                e=OxmlElement('w:'+side);e.set(qn('w:val'),'single');e.set(qn('w:sz'),'4');e.set(qn('w:color'),'D9D9D9');b.append(e)
            pr.append(b)
            mar=OxmlElement('w:tcMar')
            for side in ['top','bottom','left','right']:
                e=OxmlElement('w:'+side);e.set(qn('w:w'),'70');e.set(qn('w:type'),'dxa');mar.append(e)
            pr.append(mar)
            if ri==0:
                sh=OxmlElement('w:shd');sh.set(qn('w:fill'),'EDEDED');pr.append(sh)
            for para in c.paragraphs:
                para.paragraph_format.line_spacing=Pt(16);para.paragraph_format.space_after=Pt(2);para.paragraph_format.keep_with_next=False
                snap=OxmlElement('w:snapToGrid');snap.set(qn('w:val'),'0');para._p.get_or_add_pPr().append(snap)
                for r in para.runs:setfont(r,ri==0)
        trpr=row._tr.get_or_add_trPr();ns=OxmlElement('w:cantSplit');trpr.append(ns)
    repeat=OxmlElement('w:tblHeader');t.rows[0]._tr.get_or_add_trPr().append(repeat)
    return t

page(True)
p('組隊成員  球員A  陳秉宏',center=True)
sub('作品摘要')
p('本作品為 Android 手機投籃訓練 App，透過相機與 AI 辨識籃球及籃框，依連續球路判斷出手，並確認球由上往下穿框後記錄進球。系統整合球員管理、訓練目標、即時統計、歷史比較與影片回放，讓個人練習留下可追蹤的紀錄。訓練影片保留球路及當下成績，完成後可另存手機相簿；使用者也能回看片段，修正辨識錯誤。主要分析與資料儲存皆在手機本機執行，不需雲端帳號。目前已完成實機功能驗證，但真實投籃仍有漏算，尚未取得完整人工標註的辨識準確率。作品以降低人工計數負擔、提供可核對的訓練資料為目標，持續改善辨識可靠度。')
h('1 創作動機與目的')
sub('1.1 創作動機')
p('自主投籃時，球員常須同時專注姿勢、撿球及記住次數，容易遺漏出手與進球紀錄。若只憑當天的感覺評估表現，也難以比較不同訓練日的成果。由他人協助記錄需要額外人力，專用訓練設備則增加取得與使用上的限制。')
p('因此，我們希望利用日常可取得的手機相機，將影像辨識與訓練紀錄整合成一套操作流程，協助使用者減少手動計數，並透過影片核對結果，使每次練習都能留下後續可查閱的依據。')
sub('1.2 創作目的')
p('本作品的目的包含：協助自動記錄出手與進球；保存命中率與訓練時間；以目標設定及達標提醒協助安排練習；利用影片回放核對 AI 結果；透過多球員與歷史比較功能，支援同一支手機上的個人化訓練管理。')
p('系統提供的是訓練紀錄輔助，不取代正式比賽裁判或專業教練。辨識證據不足時保留無法判定，並允許使用者核對後修正整輪成績。')

page();h('2 前言')
sub('2.1 產品簡介與使用情境')
p('AI 智慧投籃訓練系統的 App 顯示名稱為「投籃訓練」。使用者固定手機，使籃框與主要球路清楚入鏡，選擇球員及目標後開始練習。手機即時分析影像、顯示出手與進球統計，並保存附有辨識標示的訓練影片。適用情境以單一球員自主練習、社團輪流使用同一設備及小規模教學示範為主。')
p('作品採用既有 SwishAI 專案及籃球偵測模型作為技術基礎，整合原生 Android 訓練流程、時間序列判斷、資料保存與影片核對功能。既有模型與框架並非本作品從零訓練或自行發明；作品重點在手機端的應用整合與訓練管理。[1][2]')
sub('2.2 系統架構')
p('系統由影像輸入、物件偵測、球路判斷、訓練管理及影片保存五個部分組成。CameraX 提供相機預覽與影格；YOLO11n 偵測模型透過 NCNN 在手機 CPU 執行；判斷引擎將連續球中心位置與時間組合成軌跡；SQLite 保存球員及每輪紀錄；影片編碼完成後，再透過 MediaStore 另存相簿。[2][3][4][5]')
p('需要觀察姿勢時，可啟用 MediaPipe Pose 骨架與角度顯示。肩膀、手肘與手腕須具有足夠可靠度才使用其資料；畫面角度受拍攝方向影響，不能直接當成精確的三維投籃角度。[6]')
sub('2.3 操作流程')
p('新增或選擇球員 → 設定出手數、進球數或時間目標 → 固定手機並開始訓練 → 查看即時計數 → 達標後繼續加練或結束 → 儲存紀錄及影片 → 回放核對並比較歷史成果。')
sub('2.4 開發範圍與使用條件')
p('本說明以 Android 1.5.1 原生 App 為範圍，主要實機為 Samsung Galaxy A54，系統版本 Android 16。模型及必要資產安裝後，核心訓練流程可在本機運作，不要求雲端登入。現階段未提供 iOS 版本、多人同時投籃歸屬判斷或球場出手位置圖；球場定位與四角校正功能在本版已停用。')
p('使用時應保持手機穩定，讓籃框與球有足夠畫面大小，避免逆光、嚴重遮擋及多球交錯。這些條件是降低辨識困難的操作建議，尚未量化成各種場景的準確率保證。')

page();h('3 作品描述與特色說明');sub('3.1 球員與訓練功能')
p('同一支手機可建立多位球員，每輪選擇一位球員訓練，依球員保存歷史紀錄。首頁顯示當日已完成輪數、出手、進球及命中率，避免不同人的訓練資料混在一起。')
p('訓練目標可設定出手數、進球數或分鐘數；設定多項時，可選擇任一達成或全部達成。全部留空則進入自由訓練。達標後發出提示並保留首次達標時間與成績分界，使用者可繼續加練，不會被自動中止。')
picture(ui,4.5,'圖 1. 球員入口與球員首頁實機畫面')
p('圖 1 為 1.5.1 實機操作截圖。右圖的測試帳號、40 次出手及 26 次進球為功能測試資料，用於確認畫面與統計流程，不代表真實投籃表現或辨識準確率。',center=False)
sub('3.2 即時回饋與操作特色')
p('訓練畫面提供計數、時間、目標狀態及球路標示，並保留暫停與結束儲存入口。暫停只停止 AI 分析及訓練計時，錄影持續保留休息過程；恢復後接續同一輪。手機旋轉不重設成績，切換至其他 App 或鎖屏則結束本輪並儲存。')

page();sub('3.3 出手判斷方式')
p('系統不以單一球影像直接計數，而是判斷同一顆球在不同時間的位置關係。觀測時間使用影格時間戳記；當球位置跳動、多球難以區分或追蹤中斷時，不任意接成同一條球路。')
picture(release_img,5.6,'圖 2. 持球與離手上升的出手判斷示意')
p('圖 2 中的紅色圓圈代表不同時間的同一顆球。若能看到可靠手臂，先記錄肩膀上方、靠近手腕的持球點，再觀測兩個離手後上升且朝籃框方向的球位置，才確認出手。只有手臂抬起或球離開手附近，尚不足以成立。')
p('未取得可靠手臂時，另有三種球路證據：完整拋物線至少四點、跨越至少 0.16 秒，須有上升、減速、框上最高點及朝框方向；近框短球路至少三點，須上升減速並達到框附近的高度條件；框上下降至少三點，前兩點在進框線上方，後續持續下降且接近籃框。各路徑均須通過時間、位移與去重條件。')
sub('3.4 進球與未確定結果')
picture(scoring_img,5.6,'圖 3. 框上觀測與向下穿過三條線的進球判斷')
p('以籃框偵測框為基準，在高度 20%、50% 與 85% 處設定進框線、中心線及出框線。球先出現在進框線上方，再向下依序穿過三條線，且穿線位置均在框中心左右各 0.6 倍框寬內，才可確認進球。一般至少需要三個路徑點；兩點例外須高信心、對準框、球大小合理且間隔不超過 0.35 秒。')
p('前後觀測可插值檢查穿線，不要求每條線剛好拍到球。球從框旁落下、入框後反彈或提早離開有效範圍，可形成未進證據；若只是遮擋、漏球或籃框失效，則保留無法判定。確認穿框但尚無出手紀錄時，會補記一次出手及進球。')

page();sub('3.5 成績管理與影片保存')
p('每輪保存出手、進球、命中率、有效訓練時間、原始目標及達標分界。每日命中率採總進球除以總出手，避免將不同出手量的單輪命中率直接平均。歷史紀錄可依日期查詢，並比較不同日期或不同輪次。')
p('使用者核對影片後，可修改整輪出手、進球、日期、球員及備註；進球不得大於出手。修改後重新計算合計，但不回寫影片上的原始 AI 顯示，也不捏造修改後的逐球時間。刪除的球員或紀錄先移入垃圾桶，30 天內可還原。')
picture(APP/'verification-1.5.1/gallery-video.png',2.35,'圖 4. 手機相簿播放實際球場訓練影片')
p('錄影保存球路與當時統計，使用 H.264 MP4、固定 540×720 畫布，最高接收頻率設定為 8 FPS，不錄製環境音。AI 分析與錄影使用不同工作流程，各保留最新待處理影格，減少排隊。圖 4 證明相簿可回放含標示影片，並非辨識正確的證明。')
p('影片完成封裝後另存至 Movies/投籃訓練/。App 內保留私有原影片供回放，相簿副本獨立存在；刪除 App 紀錄不會一併刪除相簿副本。這有利於保存影片，但會增加儲存空間。若突然斷電或程序被強制終止，尚未封裝的 MP4 仍可能無法播放。')

page();h('4 作品產業分析');sub('4.1 應用定位與相關產品')
p('本作品定位為 Android 個人投籃紀錄工具，主要對象為自主練球者、校園社團與教學示範使用者。比較選擇 HomeCourt 手機籃球訓練 App、Dribbleup Smart Basketball，以及人工紀錄方式；不同產品的訓練目的不完全相同，因此比較其功能與使用條件，不以未經同場測試的準確率排名。')
table(['比較面向','本作品','HomeCourt','Dribbleup'],[
('主要應用','投籃計數、目標及影片核對','投籃與動作追蹤、互動訓練','以控球練習、課程與回饋為主'),
('設備條件','Android 手機、一般籃球與籃框','官方提供 iPhone／iPad 設置說明','Smart Basketball 搭配 App'),
('技術方式','本機物件偵測與時間序列球路判斷','官方說明採手機 AI 與影像分析','官方說明採 App 即時追蹤球'),
('紀錄與回饋','每輪及每日統計、目標、影片回放','表現統計、即時分析及互動挑戰','練習表現與課程回饋'),
('現階段界線','功能已驗證，真實球路仍有漏算','依官方公開功能，未同場實測','訓練用途不同，未同場實測')
],[1.0,1.72,1.72,1.72],'表 1. 手機籃球訓練方案比較')
p('HomeCourt 的功能與設備描述依官方首頁及 FAQ；Dribbleup 依官方產品頁。表內僅整理公開資訊，未將沒有查到的功能判定為不具備，亦未宣稱本作品辨識效果優於商用產品。查閱日期為 2026 年 10 月 21 日。[7][8][9]')
sub('4.2 與人工紀錄比較')
p('人工紀錄的設備需求低，可直接依人眼判斷，但需持續投入注意力，紀錄完整性也依個人習慣而異。本作品將計數、目標、歷史與影片整合，降低整理紀錄的負擔；代價是必須固定手機、提供良好視野，並接受辨識誤差及事後核對需求。')
sub('4.3 作品特色與應用發展')
p('作品特色在於本機分析、同機多球員管理，以及可回看、可修正的紀錄流程。預期可作為社團訓練與教學輔助，但尚未進行市場問卷、付費意願調查或成本回收驗證，因此不推估市場規模及商業收益。後續應先改善辨識可靠度，再評估教練彙整或跨裝置備份需求。')

page();h('5 實驗結果');sub('5.1 測試環境與方法')
p('功能驗證日期為 2026 年 10 月 20 日，版本 Android 1.5.1，裝置為 Samsung Galaxy A54（SM-A5460）、Android 16。驗證包含 JVM 單元測試、APK 建置、Android lint、實機操作與影片編解碼；以下結果來自既有測試紀錄，本次文件整理未重新執行全部測試。[10]')
table(['檢查範圍','結果','可支持的結論'],[
('JVM 單元測試','186 項通過','指定邏輯與回歸案例通過'),
('建置與 lint','建置成功；0 errors、21 warnings','可產生 APK，仍有待處理警告'),
('實機檢查','25 個不同項目最終通過','相簿、資料、錄影、畫面與生命週期流程可運作'),
('相簿與影片','可解碼、不重複輸出；原副本位元組相同','完成影片可保存及回放'),
('既有資料保留','4 筆指定紀錄升級後保留','已檢查的成績欄位與影片未被覆寫'),
('真實投籃準確率','尚未取得完整人工真值','不能由功能測試推得辨識準確率')
],[1.35,2.02,2.79],'表 2. Android 1.5.1 驗證結果摘要')
p('首次完整執行 25 項實機檢查有 1 項失敗，原因是升級測試樣本重複建立 Android 自動表格。修正測試資料建構後，重跑資料庫與指定球員檢查共 13 項並通過；此為重驗，不另外加計成新的 13 項，也未將首次結果改寫為全數通過。')
sub('5.2 真實影片觀察與效能界線')
p('既有第 30 輪球場影片長約 179 秒，AI 最終記錄為 3 次出手、1 次進球。回看可見多次投籃動作，而畫面計數曾長時間停在 2，顯示仍有漏算。由於尚無完整逐球人工標註，3 投 1 中僅是系統輸出，不能當成真實總數，也不能據此計算正確率。')
p('沿用架構的 1.4.0 短片編碼驗證曾得到約 6.62 FPS；分析短時取樣約 6.3～8.3 FPS。這些是不同條件下的歷史樣本，不能當作 1.5.1 長時間效能保證，更不代表投籃準確度或耗電結果。[11]')
sub('5.3 後續辨識評估方法')
p('後續應逐球人工標記出手時間與進球結果，以同一球事件配對 AI 輸出，分別統計正確偵測、漏算及重複誤算，再依遠近、角度、光線與遮擋分組。現階段尚未完成此評估，不填入推估準確率。')

page();h('6 結論與建議');sub('6.1 結論')
p('本作品已將手機影像分析與投籃訓練紀錄整合為可操作的 Android App，提供多球員管理、目標設定、即時計數、歷史比較、影片回放與成績編輯。使用者可完成從開始練習、達標提醒到儲存與核對的流程，不需在訓練後另行整理多份資料。')
p('技術上，系統以連續球位置及時間判斷出手，並要求由上往下依序穿過三條線才確認進球；對遮擋或不完整證據保留無法判定，避免將模型單次分類直接當作得分。系統同時保存當下影片與原始 AI 顯示，讓使用者能追查結果並修正整輪紀錄。')
p('目前功能與資料保存已有測試證據，但真實球場仍存在漏算，尚未完成跨場地、跨裝置的辨識準確率評估。因此，本作品現階段適合作為訓練紀錄原型與輔助工具，不能宣稱已全面取代人工判斷或能保證提升球員命中率。')
sub('6.2 辨識改善建議')
p('優先建立逐球人工真值，將問題區分為球／籃框漏偵測、球身分追錯、觀測間隔過大及穿框規則不符，再針對實際原因調整。遠距小球、逆光、遮擋和多人交錯應納入失敗案例；若確認模型本身是瓶頸，再蒐集並標註代表性資料進行微調。')
p('判斷條件應兼顧漏算與誤算，不能只放寬門檻追求較多出手數。每次調整後，應以相同影片及固定標註重新比較，檢查是否增加重複計數、把傳球當投籃，或把框旁落球當進球。')
sub('6.3 使用與系統改善建議')
p('後續可加強手機擺放提示、長時間溫度及耗電量測，並擴充不同 Android 裝置與舊版儲存權限的實機驗證。對影片空間不足、封裝中斷及使用者誤刪，應持續提供清楚提示與恢復機制。')
p('待核心辨識穩定後，再評估資料備份、教練檢視或跨裝置同步等需求。若新增逐球人工校正，應保留原始判斷與修改紀錄，讓統計具有可追溯性。未來應用價值需透過實際使用者回饋與持續訓練研究驗證，避免將功能完成直接等同於訓練成效。')

page();h('7 參考文獻')
p('以下網路資料之查閱日期皆為 2026 年 10 月 21 日；未標示出版年代者註明無日期。測試報告屬本作品專案內部驗證資料。')
refs=[
('[1] sPappalard, “SwishAI”, GitHub 專案文件, 無日期。','https://github.com/sPappalard/SwishAI'),
('[2] Ultralytics, “Ultralytics YOLO11”, Ultralytics 技術文件, 無日期。','https://docs.ultralytics.com/models/yolo11/'),
('[3] Tencent, “ncnn”, GitHub 專案文件, 無日期。','https://github.com/Tencent/ncnn'),
('[4] Google, “CameraX overview”, Android Developers, 無日期。','https://developer.android.com/media/camera/camerax'),
('[5] Google, “Access media files from shared storage”, Android Developers, 無日期。','https://developer.android.com/training/data-storage/shared/media'),
('[6] Google, “Pose landmark detection guide”, Google AI Edge 技術文件, 無日期。','https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker'),
('[7] HomeCourt, “HomeCourt”, 官方產品介紹, 無日期。','https://www.homecourt.ai/'),
('[8] HomeCourt, “FAQ”, 官方支援文件, 無日期。','https://www.homecourt.ai/faq'),
('[9] Dribbleup, “Smart Basketball”, 官方產品介紹, 無日期。','https://dribbleup.com/products/smart-basketball'),
('[10] AI 智慧投籃訓練系統專案,「投籃訓練 Android 1.5.1 驗證」, 專案內部測試報告, 2026 年 10 月 20 日。','專案檔案：mobile-android/verification-1.5.1/REPORT.md'),
('[11] AI 智慧投籃訓練系統專案,「SwishAI 練球小島 1.4.0 驗證」, 專案內部測試報告, 2026 年 10 月 19 日。','專案檔案：mobile-android/verification-a54/island-1.4.0/REPORT.md')
]
for a,b in refs:
    para=p(a,keep=True);para.paragraph_format.space_after=Pt(1)
    para=p(b);para.paragraph_format.space_after=Pt(7)

doc.core_properties.title='AI 智慧投籃訓練系統作品說明書'
doc.core_properties.subject='2026全國大專院校產學創新實作競賽'
doc.core_properties.author='球員A、陳秉宏'
doc.core_properties.comments=''
doc.save(FINAL)

# Preserve unrelated package parts exactly; content/style edits and new images are intentional.
from zipfile import ZipFile, ZIP_DEFLATED
with ZipFile(REF) as z:original={n:z.read(n) for n in z.namelist()}
with ZipFile(FINAL) as z:created={n:z.read(n) for n in z.namelist()}
mutable={'word/document.xml','word/styles.xml','docProps/core.xml','word/_rels/document.xml.rels','[Content_Types].xml'}
for n,b in original.items():
    if n not in mutable:created[n]=b
with ZipFile(FINAL,'w',ZIP_DEFLATED) as z:
    for n,b in created.items():z.writestr(n,b)
assert all(created[n]==b for n,b in original.items() if n not in mutable)
print(FINAL)
print('Planned pages',len(pages),'Pictures',len(doc.inline_shapes))
