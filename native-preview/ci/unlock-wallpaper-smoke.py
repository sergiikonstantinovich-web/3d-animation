"""Primary secure unlock, idle recovery, and wallpaper UI regression on a fresh CI emulator."""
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
    Path("primary-smoke").mkdir(exist_ok=True)
    Path("primary-smoke", name + ".png").write_bytes(data)

def all_ids(item):
    if not item:
        return []
    if item.get("type") == "folder":
        return [a["packageName"] for a in item["apps"]]
    return [item["packageName"]]

def ui_tree():
    adb("shell","uiautomator","dump","--compressed","/sdcard/check.xml")
    return ET.fromstring(adb("exec-out","cat","/sdcard/check.xml"))
def click_label(label):
    adb("shell","uiautomator","dump","--compressed","/sdcard/promo.xml")
    root=ET.fromstring(adb("exec-out","cat","/sdcard/promo.xml"))
    node=next(n for n in root.iter("node") if label in (n.get("text",""),n.get("content-desc","")) and n.get("clickable")=="true")
    a,b,c,d=map(int,re.findall(r"\d+",node.get("bounds","")))
    tap((a+c)/2,(b+d)/2)

# Verify installed app inventory is present on the real default workspace.
root=read_prefs()
before=layout(root)
prior={id for p in before["pages"] for item in p["apps"] for id in all_ids(item)}|{id for item in before["dock"] for id in all_ids(item)}
assert set(FIXTURES)<=prior, "Fixture apps missing from initial workspace"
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
def first_page():
    adb("shell","input","swipe","250","1250","850","1250","350")
    time.sleep(1.6)
    assert layout(read_prefs())["active"] == 0, "First page not settled"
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
# Pick a genuine, occupied desktop slot on the actual device geometry, away
# from screen edges. Compare its entire local region, not only a coarse grid.
deck_node=next(n for n in ui_tree().iter("node") if n.get("content-desc","").startswith("Рабочий стол:"))
x1,y1,x2,y2=map(int,re.findall(r"\d+",deck_node.get("bounds","")))
w,h=x2-x1,y2-y1
grid_top=65*DENSITY
grid_bottom=h-(108 if h/DENSITY<580 else 130)*DENSITY
cell_width=(w-30*DENSITY)/4
cell_height=(grid_bottom-grid_top)/6
source_index=next(i for i,item in enumerate(lock_layout["pages"][0]["apps"]) if item is not None)
sx=round(x1+15*DENSITY+cell_width*((source_index%4)+.5))
sy=round(y1+grid_top+cell_height*((source_index//4)+.5))
mx=round(sx+cell_width*.35)
my=round(sy+cell_height*.25)
def drag_region_sample():
    raw=adb("exec-out","screencap")
    width,height,_=struct.unpack_from("<III",raw)
    offset=len(raw)-width*height*4
    assert offset in (12,16)
    return bytes(raw[offset+(y*width+x)*4+c] for y in range(max(0,sy-120),min(height,my+120),3) for x in range(max(0,sx-120),min(width,mx+120),3) for c in range(3))
drag_baseline=drag_region_sample()
pending_interval=None
adb("shell","locksettings","set-pin","2468")
try:
    adb("shell","settings","put","secure","lock_screen_lock_after_timeout","0")
    for cycle in range(4):
        if cycle==2:
            # Immediate sleep after DOWN, without any injected UP. Uptime
            # bounds conservatively show whether it preceded the 300ms hold.
            times=adb("shell",f"cat /proc/uptime; input motionevent DOWN {sx} {sy}; input keyevent 223; cat /proc/uptime").decode().splitlines()
            pending_interval=float(times[-1].split()[0])-float(times[0].split()[0])
            print("DOWN-to-screen-sleep device uptime bound",pending_interval,"seconds")
        elif cycle==3:
            # Enter an actual active long-press drag. No UP is injected
            # before screen sleep; the real activity/keyguard must cancel it.
            motion("DOWN",sx,sy)
            time.sleep(.65)
            motion("MOVE",mx,my)
            time.sleep(.35)
            capture("interrupted-drag-before")
            assert mean_difference(drag_baseline,drag_region_sample())>2.0, "Active drag overlay was not established"
            assert layout(read_prefs())==lock_layout, "In-progress drag prematurely changed saved layout"
            adb("shell","input","keyevent","223")
        else:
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
        if cycle>=2:
            assert mean_difference(drag_baseline,drag_region_sample())<1.0, "Lingering drag overlay or changed icon region after unlock"
            print("Interrupted press/drag restored original icon region",cycle)
        assert node_click("Приложения",True), "Drawer button not usable after unlock"
        time.sleep(.6)
        adb("shell","input","keyevent","4")
        time.sleep(.8)
finally:
    adb("shell","locksettings","clear","--old","2468")
print("Actual secure screen lock/unlock four times: home header, render, exact layout, and drawer verified.")
if pending_interval is not None and pending_interval<.3:
    print("Pending (pre-300ms long-press) screen interruption verified.")
else:
    print("Immediate DOWN/lock path verified; timing did not conclusively establish a pre-300ms pending hold.")
print("Active drag interrupted by screen lock; original local region and exact layout restored.")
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
    tap(12,1400)
    time.sleep(2)
    capture("unlock-home-switch")
    assert layout(read_prefs())==lock_layout, "HOME switch changed saved layout"
    assert mean_difference(lock_sample,render_sample())<3.0, "Home render changed after HOME switch"
    print("Default HOME switched to original launcher and back; exact layout and render verified.")


# Primary interruption checks are complete before unrelated theme selection.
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
first_page()
selected_colors=rendered_edge_colors()
assert old_colors!=selected_colors, (old_colors,selected_colors)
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

