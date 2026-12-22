import re, subprocess, time, wave, os
def sh(*a): return subprocess.run(["adb","shell",*a],capture_output=True,text=True).stdout
def adb(*a): print(subprocess.run(["adb",*a],capture_output=True,text=True))
def ui():
    sh("uiautomator","dump","/sdcard/u.xml"); return sh("cat","/sdcard/u.xml")
def tocca(testo, tentativi=8):
    for _ in range(tentativi):
        x=ui()
        for n in re.findall(r"<node[^>]*>",x):
            t=re.search(r' text="([^"]*)"',n).group(1); d=re.search(r'content-desc="([^"]*)"',n).group(1)
            if testo.lower() in (t.lower(),d.lower()):
                a,b,c,e=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())
                sh("input","tap",str((a+c)//2),str((b+e)//2)); time.sleep(2); return True
        time.sleep(2)
    print("NON TROVATO",testo,re.findall(r' text="([^"]+)"',x)); return False
P="it.officina.djvirtuale"
def stato(nome):
    d=sh("dumpsys","media_session"); i=d.find("package="+P)
    print("==",nome); print("\n".join(r.strip() for r in d[i:i+2500].splitlines() if re.search("state=|metadata|queueTitle|size=",r)))
    print(sh("run-as",P,"cat","shared_prefs/impostazioni.xml"))
for n in ["In The Mood - Release","Je Veux - Zaz","Fever - Peggy Lee","Sixteen Tons - Tennessee Ernie Ford","Splanky - Count Basie"]:
    with wave.open("/tmp/x.wav","wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000); w.writeframes(b"\0\1"*8000*120)
    adb("push","/tmp/x.wav","/sdcard/Music/"+n+".wav")
adb("install","app/build/outputs/apk/debug/app-debug.apk")
sh("logcat","-c")
sh("am","start","-n",P+"/.MainActivity"); time.sleep(6)
tocca("Scegli la cartella della musica"); 
if not tocca("Music",3): tocca("Show roots"); tocca("Android SDK built for x86_64",2); tocca("Music")
tocca("Use this folder"); tocca("Allow"); time.sleep(6)
def voce(q):
    sh("am start -a android.media.action.MEDIA_PLAY_FROM_SEARCH -n "+P+"/.MainActivity --es query '"+q+"'"); time.sleep(5); stato("voce: "+q)
stato("dopo cartella")
voce("in the mud su DJ virtuale"); voce("je ve di zaz"); voce("bohemian rhapsody")
sh("input","keyevent","KEYCODE_MEDIA_NEXT"); time.sleep(2); stato("tasto avanti")
sh("input","keyevent","KEYCODE_MEDIA_PAUSE"); time.sleep(2); stato("tasto pausa")
sh("am","force-stop",P); voce("fever peggy lee")
print("== servizi",sh("dumpsys","package",P)[:0]); print(re.findall(r".*MediaBrowserService.*\n.*",sh("dumpsys","package",P)))
print("== CRASH"); print(sh("logcat","-d","-b","crash"))
