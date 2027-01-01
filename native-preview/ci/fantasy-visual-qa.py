import re,subprocess as sp,time,xml.etree.ElementTree as ET
from pathlib import Path
P="com.example.flip3dlauncher.testnext"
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
def choose(label):
 if selected(label):return
 for _ in range(5):
  if click(label) and selected(label):return
  assert click("Следующие обои")
 raise AssertionError("Selection not found: "+label)
def capture(name):
 data=adb("exec-out","screencap","-p");assert data.startswith(b"\x89PNG\r\n\x1a\n")
 Path("fantasy-qa").mkdir(exist_ok=True);Path("fantasy-qa",name+".png").write_bytes(data)
def tilt(degrees):
 import math
 angle=math.radians(degrees)
 value=f"0:{9.81*math.cos(angle):.4f}:{9.81*math.sin(angle):.4f}"
 print("sensor pitch",degrees,adb("emu","sensor","set","acceleration",value).decode().strip());time.sleep(2.5)
def apply(expected):
 assert click("Применить на рабочий стол и блокировку")
 time.sleep(10)
 root=ET.fromstring(adb("exec-out","run-as",P,"cat","shared_prefs/launcher_prefs.xml"))
 assert root.find("string[@name='native_wallpaper']").text==expected
 assert any(n.get("content-desc","").startswith("Рабочий стол:") for n in ui().iter("node"))
tilt(0)
assert click("Обои",True)
assert click("Фэнтези")
choose("Владыка пламени")
for name,angle in [("01-moon-neutral",0),("02-moon-20deg",20),("03-moon-45deg",45),("04-moon-reverse20",20),("05-moon-back",0),("06-moon-negative45",-45)]:
 tilt(angle);assert selected("Владыка пламени");capture(name)
tilt(0)
apply("EMBER_SOVEREIGN")
tilt(0);capture("07-demon-home-neutral")
tilt(20);capture("08-demon-home-mid")
tilt(45);capture("09-demon-home-full")
tilt(0);capture("10-demon-home-back")
assert click("Обои",True)
assert click("Фотореализм")
choose("Между станциями")
tilt(0);capture("11-subway-still-neutral")
tilt(45);capture("12-subway-still-tilted")
apply("BETWEEN_STATIONS")
tilt(0);capture("13-subway-home-neutral")
tilt(45);capture("14-subway-home-tilted")
assert click("Обои",True)
assert click("Фотореализм")
choose("Пока город спешит")
tilt(0);capture("15-city-still-neutral")
tilt(-45);capture("16-city-still-tilted")
apply("CITY_HURRIES")
tilt(0);capture("17-city-home-neutral")
tilt(45);capture("18-city-home-tilted")
print("45-degree signed eclipse sweep and reverse captured. Both static photoreal originals selected, applied, persisted, and recorded while tilting.")
