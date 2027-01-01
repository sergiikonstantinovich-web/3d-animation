import re,subprocess as sp,time,xml.etree.ElementTree as ET
from pathlib import Path
P="com.example.flip3dlauncher.dragpreview"
def adb(*args):return sp.check_output(["adb",*args],timeout=60)
def ui():
 adb("shell","uiautomator","dump","--compressed","/sdcard/qa.xml")
 return ET.fromstring(adb("exec-out","cat","/sdcard/qa.xml"))
def click(label,contains=False):
 for n in ui().iter("node"):
  vals=(n.get("text",""),n.get("content-desc",""))
  if any(label in v if contains else label==v for v in vals) and n.get("clickable")=="true":
   a,b,c,d=map(int,re.findall(r"\d+",n.get("bounds","")))
   if c-a>=45 and d-b>=25:
    adb("shell","input","tap",str((a+c)//2),str((b+d)//2));time.sleep(.5);return True
 return False
def selected(label):
 return any(n.get("text","")==label and n.get("clickable")=="false" for n in ui().iter("node"))
def capture(name):
 data=adb("exec-out","screencap","-p");assert data.startswith(b"\x89PNG\r\n\x1a\n")
 Path("fantasy-qa").mkdir(exist_ok=True);Path("fantasy-qa",name+".png").write_bytes(data)
def tilt(value):
 result=adb("emu","sensor","set","acceleration",value).decode();print("sensor",value,result.strip());time.sleep(2)
tilt("0:9.81:0")
assert click("Обои",True)
assert click("Фэнтези")
for _ in range(5):
 if click("Владыка пламени") and selected("Владыка пламени"):break
 assert click("Следующие обои")
assert selected("Владыка пламени"),"Demon title was never selected"
capture("01-demon-neutral")
tilt("0:9.22:3.35")
assert selected("Владыка пламени")
capture("02-demon-tilt")
assert selected("Владыка пламени")

tilt("0:9.81:0")
assert click("Применить на рабочий стол и блокировку")
time.sleep(10)
root=ET.fromstring(adb("exec-out","run-as",P,"cat","shared_prefs/launcher_prefs.xml"))
assert root.find("string[@name='native_wallpaper']").text=="EMBER_SOVEREIGN"
assert any(n.get("content-desc","").startswith("Рабочий стол:") for n in ui().iter("node"))
tilt("0:9.81:0")
capture("03-home-neutral")
tilt("0:9.22:3.35")
capture("04-home-tilt")
tilt("0:9.81:0")
capture("05-home-return-neutral")
assert click("Обои",True)
assert click("Фэнтези")
for _ in range(6):
 if click("Астральный страж") and selected("Астральный страж"):break
 assert click("Предыдущие обои")
assert selected("Астральный страж")
capture("06-knight-neutral")
tilt("0:9.22:3.35")
capture("07-knight-tilt")
assert selected("Астральный страж")
print("Selected demon title verified; applied wallpaper persisted, actual launcher home visible, neutral and tilt captured.")

tilt("0:9.81:0")
assert click("Фотореализм")
assert selected("Между станциями")
capture("08-photo-neutral")
tilt("3.35:9.22:0")
capture("09-photo-roll")
assert selected("Между станциями")
tilt("0:9.81:0")
assert click("Применить на рабочий стол и блокировку")
time.sleep(10)
photo=ET.fromstring(adb("exec-out","run-as",P,"cat","shared_prefs/launcher_prefs.xml"))
assert photo.find("string[@name='native_wallpaper']").text=="BETWEEN_STATIONS"
assert any(n.get("content-desc","").startswith("Рабочий стол:") for n in ui().iter("node"))
capture("10-photo-home-neutral")
tilt("3.35:9.22:0")
capture("11-photo-home-roll")
print("Photoreal portrait selected, applied, persisted; both neutral and normal roll captured.")
