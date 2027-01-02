"""Exercise the actual Android launcher folder UI; only fresh CI emulator data."""
import json
import math
import os
from pathlib import Path
import re
import subprocess as sp
import time
import xml.etree.ElementTree as ET

PKG = "com.example.flip3dlauncher.testnext"
ACTIVITY = PKG + "/com.example.flip3dlauncher.MainActivity"
PREFS = "shared_prefs/launcher_prefs.xml"
DENSITY = 420 / 160
FIXTURES = [f"com.flip.testfixture.app{i:02d}" for i in range(18)]
ADB = os.environ.get("ADB", "adb")

def adb(*args, input=None):
    return sp.check_output([ADB, *args], input=input, timeout=60)

def tap(x, y):
    adb("shell", "input", "tap", str(round(x)), str(round(y)))

def motion(action, x, y):
    adb("shell", "input", "motionevent", action, str(round(x)), str(round(y)))

def read_prefs():
    return ET.fromstring(adb("exec-out", "run-as", PKG, "cat", PREFS))

def layout(root):
    return json.loads(root.find("string[@name='workspace_layout_v1']").text)

def folder_members(snapshot):
    return [a["packageName"] for a in snapshot["pages"][0]["apps"][0]["apps"]]

def capture(name):
    data = adb("exec-out", "screencap", "-p")
    assert data.startswith(b"\x89PNG\r\n\x1a\n")
    Path("folder-smoke").mkdir(exist_ok=True)
    Path("folder-smoke", name + ".png").write_bytes(data)

def all_ids(item):
    if not item:
        return []
    if item.get("type") == "folder":
        return [a["packageName"] for a in item["apps"]]
    return [item["packageName"]]

# Populate a deterministic folder with REAL launchable test fixture packages.
# Do not rely on the number of system apps shipped in a particular emulator.
root = read_prefs()
before = layout(root)
prior = set(x for p in before["pages"] for item in p["apps"] for x in all_ids(item))
prior |= set(x for item in before["dock"] for x in all_ids(item))
assert set(FIXTURES) <= prior, (prior, FIXTURES)
dock = before["dock"]
dock_ids = set(x for item in dock for x in all_ids(item))
remaining = sorted(prior - dock_ids - set(FIXTURES))
# In case the default dock includes one of our fixture packages, remove it there.
# The deliberately seeded folder owns all fixture IDs exactly once.
for index,item in enumerate(dock):
    if item and set(all_ids(item)) & set(FIXTURES):
        extras = [x for x in all_ids(item) if x not in FIXTURES]
        remaining.extend(extras)
        dock[index] = None
items = [{"type":"folder","id":"ci_fixture","title":"Папка-тест","apps":[{"packageName":x} for x in FIXTURES]}]
items += [{"packageName":x} for x in sorted(set(remaining))]
pages = []
for i in range(0, len(items), 24):
    page = items[i:i+24]
    pages.append({"name":f"Экран {i//24+1}","apps":page + [None]*(24-len(page))})
before.update({"active":0,"pages":pages,"dock":dock})
root.find("string[@name='workspace_layout_v1']").text = json.dumps(before, ensure_ascii=False, separators=(",",":"))
adb("shell","am","force-stop",PKG)
adb("shell",f"run-as {PKG} sh -c 'cat > {PREFS}'",input=ET.tostring(root,encoding="utf-8",xml_declaration=True))
adb("shell","am","start","-n",ACTIVITY)
time.sleep(8)
assert folder_members(layout(read_prefs())) == FIXTURES
adb("shell","uiautomator","dump","--compressed","/sdcard/folder.xml")
ui = ET.fromstring(adb("exec-out","cat","/sdcard/folder.xml"))
node = next(n for n in ui.iter("node") if n.get("content-desc","").startswith("Рабочий стол:"))
x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds","")))
w,h=x2-x1,y2-y1
grid_top=65*DENSITY
grid_bottom=h-(108 if h/DENSITY<580 else 130)*DENSITY
cell_width=(w-30*DENSITY)/4
cell_height=(grid_bottom-grid_top)/6
capture("01-before")
tap(x1+15*DENSITY+cell_width/2,y1+grid_top+cell_height/2)
time.sleep(.5)
capture("02-open")
fw=min(w-40*DENSITY,380*DENSITY)
fh=min(max(h-100*DENSITY,110*DENSITY),520*DENSITY)
left=x1+(w-fw)/2
top=y1+(h-fh)/2
row=(fh-110*DENSITY)/5
cy=top+55*DENSITY+row/2
src=left+fw/6
edge=left+fw-10*DENSITY
dst=left+fw/2
# Rapid opposite horizontal swipes must not launch an app, close the folder,
# or poison the following drag. The actual cross-page assertion below checks
# that the UI returned to page one and still accepts a long press.
adb("shell","input","swipe",str(round(left+fw*.80)),str(round(cy)),str(round(left+fw*.20)),str(round(cy)),"140")
adb("shell","input","swipe",str(round(left+fw*.20)),str(round(cy)),str(round(left+fw*.80)),str(round(cy)),"140")
time.sleep(.4)
capture("02b-rapid-opposite-swipes")
# Page one outward LEFT: side ownership survives even outside the card.
left_out=max(x1+2,left-8*DENSITY)
motion("DOWN",src,cy)
time.sleep(.45)
motion("MOVE",left_out,cy)
time.sleep(.85)
capture("02c-first-outward")
motion("UP",left_out,cy)
time.sleep(.35)
assert folder_members(layout(read_prefs()))==FIXTURES
# The following real cross-page drag also proves the card remained open.
motion("DOWN",src,cy)
time.sleep(.45)
motion("MOVE",edge,cy)
time.sleep(.9)
capture("03-drag-page-two")
motion("MOVE",dst,cy)
time.sleep(.1)
motion("UP",dst,cy)
time.sleep(.8)
snapshot=layout(read_prefs())
actual=folder_members(snapshot)
expected=FIXTURES[:]
expected[0],expected[16]=expected[16],expected[0]
assert actual==expected, f"Cross-page drop mismatch: {actual}"
assert len(actual)==len(set(actual))
capture("04-drop-complete")
# Page two outward RIGHT: should stay in the multipage folder, not export.
right_out=min(x2-2,left+fw+8*DENSITY)
motion("DOWN",src,cy)
time.sleep(.45)
motion("MOVE",right_out,cy)
time.sleep(.85)
capture("04b-last-outward")
motion("UP",right_out,cy)
time.sleep(.35)
assert folder_members(layout(read_prefs()))==expected
# Opposite side can still page back even from outside the card.
motion("DOWN",src,cy)
time.sleep(.45)
motion("MOVE",left_out,cy)
time.sleep(.9)
motion("MOVE",src,cy)
motion("UP",src,cy)
time.sleep(.7)
expected[15],expected[0]=expected[0],expected[15]
assert folder_members(layout(read_prefs()))==expected
adb("shell","input","keyevent","4")
time.sleep(.4)
capture("05-closed")
adb("shell","am","force-stop",PKG)
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
assert folder_members(layout(read_prefs()))==expected
# Drag through the top edge; the modal must close and the original app can
# be returned to its folder (no layout mutation), preserving the old exit route.
tap(x1+15*DENSITY+cell_width/2,y1+grid_top+cell_height/2)
time.sleep(.45)
motion("DOWN",src,cy)
time.sleep(.45)
motion("MOVE",src,top-8*DENSITY)
time.sleep(.25)
capture("06-vertical-exit")
home_x=x1+15*DENSITY+cell_width/2
home_y=y1+grid_top+cell_height/2
motion("MOVE",home_x,home_y)
motion("UP",home_x,home_y)
time.sleep(.6)
assert folder_members(layout(read_prefs()))==expected
print("Actual touch path: both outward side releases retained folder; right/left page turns, exact order after restart, vertical exit and return verified.")


# Verify the new top-level folder swap via actual desktop DND, plus both
# vertical swipe directions and the sole header entry point for the drawer.
root=read_prefs()
swap_layout=layout(root)
all_current=set(x for p in swap_layout["pages"] for item in p["apps"] for x in all_ids(item))
all_current |= set(x for item in swap_layout["dock"] for x in all_ids(item))
dock_ids=set(x for item in swap_layout["dock"] for x in all_ids(item))
folder_a={"type":"folder","id":"ci_swap_a","title":"Первая","apps":[{"packageName":id} for id in FIXTURES[:9]]}
folder_b={"type":"folder","id":"ci_swap_b","title":"Вторая","apps":[{"packageName":id} for id in FIXTURES[9:]]}
swap_items=[folder_a,folder_b]+[{"packageName":id} for id in sorted(all_current-dock_ids-set(FIXTURES))]
swap_pages=[]
for p in range(0,len(swap_items),24):
    batch=swap_items[p:p+24]
    swap_pages.append({"name":f"Экран {p//24+1}","apps":batch+[None]*(24-len(batch))})
swap_layout.update({"active":0,"pages":swap_pages})
root.find("string[@name='workspace_layout_v1']").text=json.dumps(swap_layout,ensure_ascii=False,separators=(",",":"))
adb("shell","am","force-stop",PKG)
adb("shell",f"run-as {PKG} sh -c 'cat > {PREFS}'",input=ET.tostring(root,encoding="utf-8",xml_declaration=True))
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
assert layout(read_prefs())["pages"][0]["apps"][:2]==[folder_a,folder_b]
desktop_x1=x1+15*DENSITY+cell_width/2
desktop_x2=desktop_x1+cell_width
desktop_y=y1+grid_top+cell_height/2
capture("07-swap-before")
motion("DOWN",desktop_x1,desktop_y)
time.sleep(.45)
motion("MOVE",desktop_x2,desktop_y)
time.sleep(.12)
motion("UP",desktop_x2,desktop_y)
time.sleep(.7)
assert layout(read_prefs())["pages"][0]["apps"][:2]==[folder_b,folder_a]
capture("08-swap-after")
def ui_tree():
    adb("shell","uiautomator","dump","--compressed","/sdcard/check.xml")
    return ET.fromstring(adb("exec-out","cat","/sdcard/check.xml"))
def drawer_open():
    return any(n.get("text","")=="Приложения" for n in ui_tree().iter("node"))
# Both gestures are genuine vertical movements inside the grid, not the header/dock.
middle_x=x1+w/2
top_y=y1+grid_top+cell_height
bottom_y=y1+grid_bottom-cell_height
for first,last in [(bottom_y,top_y),(top_y,bottom_y)]:
    adb("shell","input","swipe",str(round(middle_x)),str(round(first)),str(round(middle_x)),str(round(last)),"240")
    time.sleep(.35)
    assert not drawer_open(), "Vertical swipe opened the drawer"
    assert layout(read_prefs())["pages"][0]["apps"][:2]==[folder_b,folder_a]
header=next(n for n in ui_tree().iter("node") if "Приложения" in n.get("text","") and n.get("text","")!="Приложения")
a,b,c,d=map(int,re.findall(r"\d+",header.get("bounds","")))
tap((a+c)/2,(b+d)/2)
time.sleep(.6)
assert drawer_open(), "Header no longer opens the drawer"
capture("09-header-drawer")
adb("shell","input","keyevent","4")
time.sleep(.4)
adb("shell","am","force-stop",PKG)
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
assert layout(read_prefs())["pages"][0]["apps"][:2]==[folder_b,folder_a]
print("Actual desktop folder swap preserved exact identities, titles, contents; both vertical swipes left drawer closed, header opened drawer, restart verified.")

# Required sparse-layout sorting smoke: actually use the sort button, inspect
# persisted output and compare the exact catalog/dock before and after.
root=read_prefs()
promo=layout(root)
all_current=set(x for p in promo["pages"] for item in p["apps"] for x in all_ids(item))
all_current |= set(x for item in promo["dock"] for x in all_ids(item))
dock_ids=set(x for item in promo["dock"] for x in all_ids(item))
original_dock=promo["dock"]
entries=[{"packageName":id} for id in sorted(all_current-dock_ids)]
count=min(10,len(entries))
promo_pages=[{"name":f"Экран {p+1}","apps":[None]*24} for p in range(count)]
for i,item in enumerate(entries):
    promo_pages[i%count]["apps"][i//count]=item
promo.update({"active":0,"pages":promo_pages})
root.find("string[@name='workspace_layout_v1']").text=json.dumps(promo,ensure_ascii=False,separators=(",",":"))
for preference in list(root):
    if preference.get("name","").startswith("smart_sort_"):root.remove(preference)
adb("shell","am","force-stop",PKG)
adb("shell",f"run-as {PKG} sh -c 'cat > {PREFS}'",input=ET.tostring(root,encoding="utf-8",xml_declaration=True))
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
capture("promo-before-sort")
def click_label(label):
    adb("shell","uiautomator","dump","--compressed","/sdcard/promo.xml")
    root=ET.fromstring(adb("exec-out","cat","/sdcard/promo.xml"))
    node=next(n for n in root.iter("node") if label in (n.get("text",""),n.get("content-desc","")) and n.get("clickable")=="true")
    a,b,c,d=map(int,re.findall(r"\d+",node.get("bounds","")))
    tap((a+c)/2,(b+d)/2)
def sparse_groups():
    saved=layout(read_prefs())
    grouped=[item for p in saved["pages"] for item in p["apps"] if item and item.get("type")=="folder"]
    return saved,{item["title"]:set(all_ids(item))&set(FIXTURES) for item in grouped}
for attempt in range(3):
    # A cold catalog can defer the menu until its first refresh is complete.
    # Only trigger sorting from the actual visible action; never blind-tap.
    for _ in range(5):
        if any(n.get("text","")=="Сортировать приложения" and n.get("clickable")=="true" for n in ui_tree().iter("node")):break
        click_label("Умная сортировка")
        time.sleep(1.5)
    else:
        raise AssertionError("Cold sort menu action never became available")
    click_label("Сортировать приложения")
    for _ in range(15):
        time.sleep(1)
        sorted_layout,fixture_groups=sparse_groups()
        if set(FIXTURES[:6])<=fixture_groups.get("Финансы",set()):break
    if set(FIXTURES[:6])<=fixture_groups.get("Финансы",set()):break
    # Retry only if no operation remains in flight and no layout was changed.
    # Partial/misclassified results stay a failure, never masked by retries.
    if sorted_layout!=promo or any("Подбираем категории" in n.get("text","") for n in ui_tree().iter("node")):break
    print("Cold sort action deferred; retrying only unchanged workspace",attempt+1)

capture("promo-after-sort")
print("Sparse sort fixture groups:",fixture_groups)
assert set(FIXTURES[:6])<=fixture_groups.get("Финансы",set())
assert set(FIXTURES[6:12])<=fixture_groups.get("AI",set())
assert set(FIXTURES[12:])<=fixture_groups.get("Спорт",set())
occupied=[sum(item is not None for item in p["apps"]) for p in sorted_layout["pages"]]
assert len(occupied)==max(1,(sum(occupied)+23)//24), occupied
assert max(occupied)-min(occupied)<=1, occupied
assert sorted_layout["dock"]==original_dock
after_ids=[x for p in sorted_layout["pages"] for item in p["apps"] for x in all_ids(item)]
after_ids.extend(x for item in sorted_layout["dock"] for x in all_ids(item))
assert len(after_ids)==len(all_current) and set(after_ids)==all_current
print(f"Actual sparse sorting entry point: {count} old pages -> {len(occupied)} balanced pages {occupied}, all apps/dock preserved.")
catalog_rows=json.loads(adb("exec-out","run-as",PKG,"cat","cache/launcher-catalog-v1.json"))["apps"]
catalog_flags={row["id"]:row.get("systemApp") for row in catalog_rows}
assert catalog_flags.get("com.android.settings") is True, catalog_flags
assert all(catalog_flags.get(id) is False for id in FIXTURES)
grouped=[item for page in sorted_layout["pages"] for item in page["apps"] if item and item.get("type")=="folder"]
assert any(item["title"]=="Google" for item in grouped)
print("Actual Android PackageManager system flag persisted for stock Settings, not for installed fixtures; Google publisher folder preserved.")



# Explicit flatten action: cancellation leaves layout intact; confirmation
# creates compact standalone rows with the same inventory and unchanged dock.
def has_label(label):
    root=ui_tree()
    return any(label in (n.get("text",""),n.get("content-desc","")) for n in root.iter("node"))
def action(name):
    # Catalog refresh can intentionally defer a rapid re-open after
    # returning focus. Never click the next action blindly.
    title={"Разобрать папки":"Разобрать папки?", "Отменить сортировку":"Отменить сортировку?"}.get(name)
    for _ in range(5):
        if not has_label(name):
            click_label("Умная сортировка")
            time.sleep(1)
        if not has_label(name):
            time.sleep(2)
            continue
        click_label(name)
        time.sleep(1)
        if title is None or has_label(title):
            return
        time.sleep(2)
    capture("smart-action-not-ready")
    raise AssertionError("Cannot open action: "+name)
action("Разобрать папки")
click_label("Отмена")
time.sleep(.4)
assert layout(read_prefs())==sorted_layout, "Flatten cancellation changed layout"
action("Разобрать папки")
capture("flatten-confirmation")
click_label("Разобрать папки")
time.sleep(1)
capture("flatten-after-click")
for _ in range(12):
    if not any(item and item.get("type")=="folder" for p in layout(read_prefs())["pages"] for item in p["apps"]):break
    time.sleep(1)
time.sleep(1)
capture("flatten-after")
flat=layout(read_prefs())
flat_ids=[x for p in flat["pages"] for item in p["apps"] for x in all_ids(item)]
flat_ids.extend(x for item in flat["dock"] for x in all_ids(item))
assert flat["dock"]==sorted_layout["dock"]
assert len(flat_ids)==len(all_current) and set(flat_ids)==all_current
assert all(item is None or item.get("type")!="folder" for p in flat["pages"] for item in p["apps"])
for p in flat["pages"]:
    used=sum(item is not None for item in p["apps"])
    assert all(p["apps"][:used]) and not any(p["apps"][used:]), p
flat_counts=[sum(item is not None for item in p["apps"]) for p in flat["pages"]]
assert len(flat_counts)==max(1,(sum(flat_counts)+23)//24)
assert max(flat_counts)-min(flat_counts)<=1
action("Отменить сортировку")
click_label("Вернуть раскладку")
time.sleep(2)
assert layout(read_prefs())==sorted_layout, "Flatten undo did not restore exact layout"
action("Разобрать папки")
click_label("Разобрать папки")
for _ in range(14):
    if not any(item and item.get("type")=="folder" for p in layout(read_prefs())["pages"] for item in p["apps"]):break
    time.sleep(1)
time.sleep(2)
flat2=layout(read_prefs())
assert flat2==flat
action("Сортировать приложения")
time.sleep(4)
re_sorted=layout(read_prefs())
re_groups={item["title"]:set(all_ids(item)) for p in re_sorted["pages"] for item in p["apps"] if item and item.get("type")=="folder"}
for name,expected in [("Финансы",FIXTURES[:6]),("AI",FIXTURES[6:12]),("Спорт",FIXTURES[12:])]:
    assert set(expected)<=re_groups.get(name,set()), (name,re_groups)
action("Сортировать приложения")
time.sleep(3)
assert layout(read_prefs())==re_sorted, "Repeated sort changed already sorted layout"
# Genuine manual drag after auto sort must be tracked; undo must warn and
# cancellation must keep that manual position.
row=re_sorted["pages"][0]["apps"]
source_index=next((i for i,item in enumerate(row) if item and item.get("type")!="folder"),next(i for i,item in enumerate(row) if item))
target_index=next(i for i,item in enumerate(row) if item is None)
def cell_center(index):
    return (desktop_x1+(index%4)*cell_width,desktop_y+(index//4)*cell_height)
sx,sy=cell_center(source_index)
dx,dy=cell_center(target_index)
motion("DOWN",sx,sy);time.sleep(.45)
motion("MOVE",dx,dy);time.sleep(.12)
motion("UP",dx,dy);time.sleep(.8)
moved=layout(read_prefs())
assert moved["pages"][0]["apps"][target_index]==row[source_index]
assert moved["pages"][0]["apps"][source_index] is None
learned=json.loads(read_prefs().find("string[@name='smart_sort_state_v2']").text)["overrides"]
key="folder-pin:"+row[source_index]["id"] if row[source_index].get("type")=="folder" else row[source_index]["packageName"]
assert key in learned, learned
action("Отменить сортировку")
assert any("ручные перемещения будут заменены" in n.get("text","") for n in ui_tree().iter("node"))
capture("undo-manual-warning")
click_label("Отмена")
time.sleep(.6)
assert layout(read_prefs())==moved
action("Отменить сортировку")
click_label("Вернуть раскладку")
time.sleep(2)
assert layout(read_prefs())==flat2, "No-op sort overwrote the previous undo"
capture("flatten-undo-after-resort")
print(f"Actual flatten UI: cancel preserved layout; {len(flat_counts)} compact pages {flat_counts}; exact undo, re-sort and no-op undo verified.")


# Required new-gallery smoke: actual header entry, four categories, explicit
# empty state, old artwork retained, all three new portrait previews.
def node_click(label,contains=False):
    for _ in range(3):
        root=ui_tree()
        for node in root.iter("node"):
            values=(node.get("text",""),node.get("content-desc",""))
            if any((label in v if contains else label==v) for v in values):
                a,b,c,d=map(int,re.findall(r"\d+",node.get("bounds","")))
                if c>a and d>b:
                    tap((a+c)/2,(b+d)/2);time.sleep(.35);return True
        time.sleep(.25)
    return False
# Apply a non-default effect through the actual Themes UI, compare the
# Deck-rendered palette before/after a cold start and capture the same held swipe.
# The menu preference alone cannot catch a receiver-shadowing initialization bug.
import struct
def rendered_edge_colors():
    raw=adb("exec-out","screencap")
    width,height,_=struct.unpack_from("<III",raw)
    offset=len(raw)-width*height*4
    assert offset in (12,16), (width,height,len(raw),offset)
    return [tuple(raw[offset+(y*width+x)*4:offset+(y*width+x)*4+3]) for x in (20,width-20) for y in (height//3,height//2,height*2//3)]
def render_sample():
    raw=adb("exec-out","screencap")
    width,height,_=struct.unpack_from("<III",raw)
    offset=len(raw)-width*height*4
    assert offset in (12,16)
    return bytes(raw[offset+(y*width+x)*4+c] for y in range(height//7,height*3//4,13) for x in range(width//12,width*11//12,13) for c in range(3))
def mean_difference(a,b):
    assert len(a)==len(b)
    return sum(abs(x-y) for x,y in zip(a,b))/len(a)
old_colors=rendered_edge_colors()
assert node_click("Темы",True)
for _ in range(7):
    if node_click("Приближение, Плавное увеличение"):
        break
    adb("shell","input","swipe","540","1410","540","600","350")
    time.sleep(.3)
else:
    raise AssertionError("Zoom theme card not found")
click_label("Применить")
time.sleep(.6)
assert read_prefs().find("int[@name='native_effect']").get("value")=="6"
adb("shell","input","keyevent","4")
time.sleep(2)
# The preceding flatten/undo can leave Deck between pages; normalize through
# a real right swipe and wait for the settled first page before sampling.
def first_page():
    adb("shell","input","swipe","250","1250","850","1250","350")
    time.sleep(1.6)
    assert layout(read_prefs())["active"] == 0, "First page not settled"
first_page()
selected_colors=rendered_edge_colors()
assert old_colors!=selected_colors, (old_colors,selected_colors)
# Real screen-off -> wake -> system lock-screen dismissal, without manually
# launching the app afterward. Verify the default HOME remains usable and no
# layout data is lost. Exercise repeated transitions with the same renderer.
original_home=adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.MAIN","-c","android.intent.category.HOME").decode().strip().splitlines()[-1]
adb("shell","cmd","package","set-home-activity",ACTIVITY)
first_page()
time.sleep(1)
lock_layout=layout(read_prefs())
lock_sample=render_sample()
capture("unlock-before")
adb("shell","locksettings","set-pin","2468")
try:
    adb("shell","settings","put","secure","lock_screen_lock_after_timeout","0")
    for cycle in range(2):
        adb("shell","input","keyevent","223")
        time.sleep(2)
        if cycle==1:
            adb("shell","cmd","deviceidle","force-idle")
            time.sleep(2)
            adb("shell","cmd","deviceidle","unforce")
        adb("shell","input","keyevent","224")
        time.sleep(2)
        def pin_prompt():
            return any("Enter your PIN" in n.get("text","") or n.get("resource-id","").endswith((":id/pinEntry",":id/key1",":id/keyguard_pin_view")) for n in ui_tree().iter("node"))
        for _ in range(5):
            if pin_prompt():break
            adb("shell","input","swipe","540","1750","540","350","500")
            time.sleep(1.5)
        else:
            assert pin_prompt(), "Secure keyguard did not show PIN keypad"
        capture("unlock-keyguard-"+str(cycle))
        adb("shell","input","text","2468")
        adb("shell","input","keyevent","66")
        for _ in range(10):
            time.sleep(1)
            tree=ui_tree()
            if any(n.get("content-desc","")=="Умная сортировка" for n in tree.iter("node")):break
        else:
            capture("unlock-failure-"+str(cycle))
            raise AssertionError("Home header missing after secure screen unlock")
        assert any("Приложения" in n.get("text","") for n in tree.iter("node"))
        assert layout(read_prefs())==lock_layout, "Unlock changed saved layout"
        capture("unlock-after-"+str(cycle))
        assert mean_difference(lock_sample,render_sample())<3.0, "Home icons render changed after unlock"
        assert node_click("Приложения",True), "Drawer button not usable after unlock"
        time.sleep(.6)
        adb("shell","input","keyevent","4")
        time.sleep(.8)
finally:
    adb("shell","locksettings","clear","--old","2468")
print("Actual secure screen lock/unlock twice: home header, render, exact layout, and drawer verified.")
if "/" in original_home and not original_home.startswith(PKG+"/"):
    adb("shell","cmd","package","set-home-activity",original_home)
    adb("shell","input","keyevent","3")
    time.sleep(2)
    adb("shell","cmd","package","set-home-activity",ACTIVITY)
    adb("shell","input","keyevent","3")
    for _ in range(10):
        time.sleep(1)
        if any(n.get("content-desc","")=="Умная сортировка" for n in ui_tree().iter("node")):break
    else:
        capture("unlock-home-switch-missing")
        raise AssertionError("HOME switch did not foreground launcher")
    # KEYCODE_HOME puts this emulator in keyboard/non-touch mode, adding
    # Android's automatic white default focus-highlight overlay to the Deck.
    # Return to normal touchscreen mode via an empty grid cell, as on phones.
    tap(540,1400)
    time.sleep(2)
    capture("unlock-home-switch")
    assert layout(read_prefs())==lock_layout, "HOME switch changed saved layout"
    assert mean_difference(lock_sample,render_sample())<3.0, "Home render changed after HOME switch"
    print("Default HOME switched to original launcher and back; exact layout and render verified.")


adb("shell","am","force-stop",PKG)
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
assert node_click("Обои",True), "Wallpaper header missing"
assert node_click("Фотореализм"), "Fourth collection missing"
empty=ui_tree()
assert any(n.get("text","")=="Между станциями" for n in empty.iter("node"))
assert any(n.get("text","")=="Применить на рабочий стол и блокировку" and n.get("enabled")=="true" for n in empty.iter("node"))
capture("10-photorealism-subway")
for _ in range(4):
    if node_click("Пока город спешит") and any(n.get("text","")=="Пока город спешит" and n.get("clickable")=="false" for n in ui_tree().iter("node")):break
    assert node_click("Следующие обои")
assert any(n.get("text","")=="Пока город спешит" and n.get("clickable")=="false" for n in ui_tree().iter("node"))
assert any(n.get("text","")=="СТАТИЧНЫЕ ОБОИ" for n in ui_tree().iter("node"))
capture("10b-photorealism-musician")
assert node_click("Фэнтези"), "Fantasy collection missing"
capture("11-moon-heroine-retained")
def select_wall(name):
    for _ in range(5):
        if node_click(name):return True
        if not node_click("Следующие обои"):break
    return False
assert select_wall("Астральный страж"), "Knight missing"
capture("12-astral-sentinel")
assert select_wall("Владыка пламени"), "Demon missing"
# Gravity sensor is a real emulator input. Capture both poses; if this specific
# emulator lacks sensor injection the hardware-only part remains explicit.
capture("13-ember-neutral")
try:
    print("Emulated acceleration neutral:",adb("emu","sensor","set","acceleration","0:0:9.8").decode().strip())
    time.sleep(.5)
    print("Emulated acceleration tilt:",adb("emu","sensor","set","acceleration","0:9.8:0").decode().strip())
    time.sleep(2)
    capture("14-ember-tilt")
except Exception as exc:
    print("Sensor injection unsupported:",type(exc).__name__)
assert select_wall("Вестница рассвета"), "Angel missing"
capture("15-dawn-herald")
def select_exact_art(name,direction="Следующие обои"):
    for _ in range(10):
        if any(n.get("text","")==name and n.get("clickable")=="false" for n in ui_tree().iter("node")):return True
        if node_click(name) and any(n.get("text","")==name and n.get("clickable")=="false" for n in ui_tree().iter("node")):return True
        if not node_click(direction):break
    return False
for label,shot in [("Изумрудная чародейка","16-emerald-sorceress"),("Звёздная ученица","17-star-mage"),("Хитрый алхимик","18-alchemist")]:
    assert select_exact_art(label), "Missing exact new art title: "+label
    capture(shot)
print("Actual gallery smoke: four categories, both static photo portraits and all six fantasy additions opened.")

# Apply the real live Ember wallpaper, then relaunch without applying it again.
# Confirm sensor callbacks reach the visible Deck after saved wallpaper restore.
assert select_exact_art("Владыка пламени","Предыдущие обои"), "Ember wallpaper not found for restore test"
click_label("Применить на рабочий стол и блокировку")
time.sleep(3)
assert read_prefs().find("string[@name='native_wallpaper']").text=="EMBER_SOVEREIGN"
adb("shell","am","force-stop",PKG)
adb("emu","sensor","set","acceleration","0:0:9.8")
adb("logcat","-c")
adb("shell","am","start","-n",ACTIVITY)
time.sleep(8)
capture("wall-motion-restored-neutral")
adb("emu","sensor","set","acceleration","0:9.8:0")
time.sleep(3)
capture("wall-motion-restored-tilt")
assert "visible tilt wall=EMBER_SOVEREIGN" in adb("logcat","-d","-s","LauncherWallMotion:D","*:S").decode(), "Saved wallpaper sensor motion not restored after cold launch"
print("Actual Ember applied then cold-restarted: saved wallpaper and visible sensor motion verified.")


# New approved static photographs: visit each actual gallery card, apply the
# last photo, confirm choice survives cold restart and remains static.
assert node_click("Обои",True), "Wallpaper header missing after live wallpaper restore"
assert node_click("Фотореализм"), "Photorealism collection missing"
for label,shot in [("Город карандашом","19-city-sketch"),("После раунда","20-after-round"),("Ночной поезд","21-night-train"),("Вес тишины","22-weight-of-silence")]:
    assert select_exact_art(label), "Missing exact new photo title: "+label
    root=ui_tree()
    assert any(n.get("text","")==label and n.get("clickable")=="false" for n in root.iter("node"))
    assert any(n.get("text","")=="СТАТИЧНЫЕ ОБОИ" for n in root.iter("node"))
    assert any(n.get("text","")=="Применить на рабочий стол и блокировку" and n.get("enabled")=="true" for n in root.iter("node"))
    capture(shot)
click_label("Применить на рабочий стол и блокировку")
time.sleep(3)
assert read_prefs().find("string[@name='native_wallpaper']").text=="WEIGHT_OF_SILENCE"
adb("shell","am","force-stop",PKG)
adb("logcat","-c")
adb("shell","am","start","-n",ACTIVITY)
time.sleep(8)
assert read_prefs().find("string[@name='native_wallpaper']").text=="WEIGHT_OF_SILENCE"
capture("23-photo-applied-restarted")
assert node_click("Обои",True), "Wallpaper header missing after static wallpaper restart"
assert select_exact_art("Вес тишины"), "Applied photo not selected after restart"
assert any(n.get("text","")=="СТАТИЧНЫЕ ОБОИ" for n in ui_tree().iter("node"))
print("Actual four additional static photos opened, all apply actions enabled, last applied persisted after cold launch.")

# Run the precise held-swipe legacy regression after all primary galleries
# and wallpaper restoration checks, using the final saved static wallpaper.
adb("shell","input","keyevent","4")
time.sleep(1)
first_page()
selected_colors=rendered_edge_colors()
assert read_prefs().find("int[@name='native_effect']").get("value")=="6"
adb("shell","setprop","log.tag.LauncherSwipePose","DEBUG")
capture("effect-zoom-before-restart")
static_zoom=render_sample()
def held_pose():
    # The emulator can apply different input-coordinate scaling after HOME
    # changes and process restart. Calibrate using the actual Deck trace;
    # never compare images taken at different animation progress.
    requested_dx=300
    for _ in range(8):
        adb("logcat","-c")
        target_x=800-requested_dx
        # Identical samples prevent Android's input resampler from extrapolating
        # a single sparse MOVE event to a different position.
        move=f"input motionevent MOVE {target_x} 1250"
        adb("shell","input motionevent DOWN 800 1250; "+("; sleep 0.1; ".join([move]*4)))
        time.sleep(.5)
        logs=adb("logcat","-d","-s","LauncherSwipePose:D","*:S").decode()
        poses=re.findall(r"start=([-0-9.]+) progress=([-0-9.]+) dx=([-0-9.]+) width=([0-9]+)",logs)
        assert poses, "Gesture did not enter horizontal render path"
        pose=tuple(map(float,poses[-1]))
        print("Held gesture pose",pose,"requested_dx",requested_dx)
        if abs(pose[0])<.001 and abs(pose[2]+300)<.001 and abs(pose[1]-300/(pose[3]*.78))<.001:
            return pose
        motion("UP",800,1250)
        time.sleep(1.6)
        first_page()
        assert pose[2]<0, "Held gesture moved in wrong direction"
        requested_dx=max(20,min(700,round(requested_dx*300/abs(pose[2]))))
    raise AssertionError("Could not calibrate actual held gesture to target pose")
before_pose=held_pose()
capture("effect-zoom-held-before")
held_zoom=render_sample()
print("Held-before difference",mean_difference(static_zoom,held_zoom))
assert mean_difference(static_zoom,held_zoom)>1.0, "Swipe did not change renderer"
motion("UP",500,1250)
time.sleep(1.6)
assert layout(read_prefs())["active"] == 1, "Swipe did not advance to second page"
first_page()
adb("shell","am","force-stop",PKG)
adb("shell","am","start","-n",ACTIVITY)
time.sleep(8)
assert read_prefs().find("int[@name='native_effect']").get("value")=="6"
assert layout(read_prefs())["active"] == 0, "Restart did not restore first page"
restarted_colors=rendered_edge_colors()
assert selected_colors==restarted_colors, (selected_colors,restarted_colors)
capture("effect-zoom-after-restart")
assert mean_difference(static_zoom,render_sample())<2.0, "First-page render changed after restart"
after_pose=held_pose()
assert before_pose==after_pose, "Held gesture poses differed"
capture("effect-zoom-held-after")
restored_hold=render_sample()
assert mean_difference(render_sample(),static_zoom)>1.0, "Restored swipe did not change renderer"
print("Held comparison difference",mean_difference(held_zoom,restored_hold))
assert mean_difference(held_zoom,restored_hold)<2.0, "Held swipe pose changed after cold restart"
motion("UP",800,1250)
time.sleep(.7)
print("Actual Themes UI applied Zoom and cold launch preserved Deck-rendered colors and swipe capture.")
