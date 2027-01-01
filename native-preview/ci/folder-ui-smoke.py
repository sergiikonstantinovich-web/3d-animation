"""Exercise the actual Android launcher folder UI; only fresh CI emulator data."""
import json
import math
import os
from pathlib import Path
import re
import subprocess as sp
import time
import xml.etree.ElementTree as ET

PKG = "com.example.flip3dlauncher.dragpreview"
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
adb("shell","input","keyevent","4")
time.sleep(.4)
capture("05-closed")
adb("shell","am","force-stop",PKG)
adb("shell","am","start","-n",ACTIVITY)
time.sleep(5)
assert folder_members(layout(read_prefs()))==expected
print("Actual touch path: opened, edge-held, paged, dropped at child 16, closed, restarted; exact order verified.")
