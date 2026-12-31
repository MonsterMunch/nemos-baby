#!/usr/bin/env python3
"""Opt-in physical-device smoke runner. Run from Termux or an ADB host.
No private UI text, screenshots, logs or credentials are exported.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import tempfile
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "ie.dory.pocket"
COMPONENT = PACKAGE + "/.MainActivity"
REPO = "MonsterMunch/nemos-baby"
API = "https://api.github.com/repos/" + REPO + "/releases?per_page=20"
DOWNLOAD = "https://github.com/" + REPO + "/releases/download/"
STATE = Path.home() / ".nemo-phone-acceptance.json"
CHECKS = ("launch","meetings","demo","library","voice","graph","ambiguity")

def run(*args, timeout=30):
    return subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                          text=True, timeout=timeout, check=True).stdout

def request(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={
        "User-Agent":"NemosBaby-phone-acceptance", "Accept":"application/vnd.github+json"}), timeout=90)

class Phone:
    def __init__(self, serial):
        self.serial = serial
    def adb(self, *args, timeout=30):
        return run("adb", "-s", self.serial, *args, timeout=timeout)
    def installed(self):
        data = self.adb("shell","dumpsys","package",PACKAGE)
        code = re.search(r"\bversionCode=(\d+)", data)
        name = re.search(r"\bversionName=(\d+)", data)
        if not code or not name:
            raise RuntimeError("Nemo must already be installed with a numeric version")
        return int(name.group(1)), int(code.group(1))
    def launch(self):
        self.adb("shell","am","start","-n",COMPONENT)
    def snapshot(self):
        path = "/data/local/tmp/nemo-acceptance-ui.xml"
        try:
            self.adb("shell","uiautomator","dump",path,timeout=25)
            xml = self.adb("shell","cat",path)
            root = ET.fromstring(xml)
            nodes = [n for n in root.iter("node") if n.get("package")==PACKAGE]
            return nodes
        finally:
            try: self.adb("shell","rm","-f",path)
            except Exception: pass
    def wait(self, pred, timeout=30):
        until = time.monotonic()+timeout
        while time.monotonic()<until:
            try:
                nodes=self.snapshot()
                if nodes:
                    found=next((n for n in nodes if pred(n)),None)
                    if found is not None: return found
            except (subprocess.SubprocessError, ET.ParseError): pass
            time.sleep(1)
        return None
    def tap(self, pred, timeout=25):
        n = self.wait(pred,timeout)
        if n is None: return False
        b = list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(b)!=4 or b[0]>=b[2] or b[1]>=b[3]: return False
        self.adb("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2))
        return True
    def back(self):
        if self.snapshot(): self.adb("shell","input","keyevent","4")
    def report(self, version, results):
        value="version="+str(version)+";"+";".join(k+"="+results[k] for k in CHECKS)
        # No shell interpolation of external or UI-derived strings.
        # The app accepts only known check names and fixed status enums.
        self.adb("shell","am","start","-f","0x20000000","-a",
                 PACKAGE+".ACCEPTANCE_RESULT","-n",COMPONENT,"--es",
                 "nemo_acceptance_result", "'"+value+"'")
        print(value,flush=True)

def label(n): return n.get("text","").strip().casefold()
def text(value): return lambda n: label(n)==value.casefold()
def begins(value): return lambda n: label(n).startswith(value.casefold())
def desc(value): return lambda n: n.get("content-desc","").strip().casefold()==value.casefold()

def release():
    with request(API) as response:
        releases=json.load(response)
    latest=None
    for item in releases:
        if item.get("draft"): continue
        tag=re.fullmatch(r"android-build-(\d+)",item.get("tag_name",""))
        if not tag: continue
        v=int(tag.group(1))
        assets={a["name"]:a["browser_download_url"] for a in item.get("assets",[])}
        legacy="nemos-baby-v0.0.%d-code%d-build%d.apk"%(v,v,v)
        if legacy not in assets or "nemos-baby.apk.sha256" not in assets: continue
        apk=assets[legacy]; checksum=assets["nemos-baby.apk.sha256"]
        if not apk.startswith(DOWNLOAD) or not checksum.startswith(DOWNLOAD): continue
        if latest is None or v>latest[0]: latest=(v,apk,checksum)
    return latest

def install(phone, candidate):
    v, apk_url, checksum_url=candidate
    installed,code=phone.installed()
    if v<=installed or v<=code: return False
    with tempfile.TemporaryDirectory() as d:
        path=Path(d)/"nemo.apk"
        with request(checksum_url) as response:
            checksum=response.read(4096).decode("ascii").split()[0].lower()
        if not re.fullmatch(r"[a-f0-9]{64}", checksum): raise RuntimeError("Invalid release checksum")
        digest=hashlib.sha256()
        with request(apk_url) as response, path.open("wb") as out:
            while True:
                block=response.read(1024*1024)
                if not block: break
                out.write(block); digest.update(block)
        if digest.hexdigest()!=checksum: raise RuntimeError("APK checksum mismatch")
        # Android enforces signing identity and refuses downgrades; never uninstall.
        phone.adb("install","-r",str(path),timeout=240)
        if phone.installed()!=(v,v): raise RuntimeError("Installed version differs from release")
    return True

def smoke(phone, version):
    r=dict.fromkeys(CHECKS,"BLOCKED")
    phone.launch()
    if not phone.wait(text("Version "+str(version)),40):
        r["launch"]="BLOCKED"; return r
    r["launch"]="PASS"
    if phone.tap(text("Meetings")) and phone.wait(text("Saved meetings")):
        r["meetings"]="PASS"
        def duplicates():
            for node in phone.snapshot():
                m=re.fullmatch(r"remove (\d+) duplicate demo\(s\)",label(node))
                if m: return int(m.group(1))
            return 0
        before=duplicates()
        if phone.tap(text("Add demo")) and phone.wait(text("Saved meetings"),40):
            # Add Demo must create or preserve the three built-in fixtures.
            # Do not tap duplicate cleanup or remove any records.
            targets=["DEMO · Project Lantern "+x for x in ("launch","supplier review","pilot review")]
            seen=set()
            for _ in range(5):
                nodes=phone.snapshot()
                for n in nodes:
                    for title in targets:
                        if label(n)==title.casefold() or n.get("content-desc","").startswith(title+" ·"): seen.add(title)
                if len(seen)==3: break
                scroll=next((n for n in nodes if n.get("scrollable")=="true"),None)
                if scroll is None: break
                bounds=list(map(int,re.findall(r"\d+",scroll.get("bounds",""))))
                if len(bounds)!=4: break
                x=(bounds[0]+bounds[2])//2;y1=int(bounds[1]+(bounds[3]-bounds[1])*.8);y2=int(bounds[1]+(bounds[3]-bounds[1])*.25)
                phone.adb("shell","input","swipe",str(x),str(y1),str(x),str(y2),"350")
            repeated=phone.tap(text("Add demo")) and phone.wait(text("Saved meetings"),40)
            r["demo"]="PASS" if len(seen)==3 and repeated and duplicates()==before else "FAIL"
        phone.back()
    else: r["meetings"]="FAIL"
    # The drawer may already be open; only touch exact app-owned UI nodes.
    if phone.tap(desc("Open chat history")) or phone.tap(text("Encyclopaedia"),3):
        if phone.wait(text("Offline encyclopaedia"),3) is None:
            phone.tap(text("Encyclopaedia"))
        if phone.wait(text("Offline encyclopaedia"),25):
            r["library"]="PASS" if phone.wait(text("Ask AI"),10) and phone.wait(text("Find sources"),10) else "FAIL"
            r["voice"]="PASS" if phone.wait(desc("Dictate into this field"),5) else "FAIL"
            if phone.tap(text("Explore graph")) and phone.wait(text("Knowledge graph")):
                if phone.tap(text("Project Lantern · DEMO")) and phone.tap(text("Explore")):
                    result=phone.wait(begins("DEMO · Knowledge graph ·"),60)
                    if result is not None:
                        match=re.search(r"(\d+) mentions",label(result))
                        r["graph"]="PASS" if match and int(match.group(1))>0 else "BLOCKED"
                    else: r["graph"]="FAIL"
                else: r["graph"]="FAIL"
                phone.back()
            else: r["graph"]="FAIL"
            if phone.tap(begins("Answer questions ·")):
                if phone.wait(begins("Resolve ambiguities ·"),25):
                    # Only open fictional demo questions, never save a decision.
                    if phone.tap(begins("DEMO ·"),5):
                        r["ambiguity"]="PASS" if phone.wait(text("AI · interpret my answer"),15) and phone.wait(desc("Dictate into this field"),5) else "FAIL"
                        phone.back()
                    else: r["ambiguity"]="BLOCKED"
                else: r["ambiguity"]="FAIL"
                phone.back()
            phone.back()
        else: r["library"]="FAIL"
    else: r["library"]="FAIL"
    return r

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--serial",required=True,help="Explicit authorised ADB device serial (adb devices)")
    p.add_argument("--watch",action="store_true",help="Poll every 10 min; run once per new release")
    p.add_argument("--install",action="store_true",help="Opt in to installing newer signed releases")
    args=p.parse_args()
    phone=Phone(args.serial)
    while True:
        try:
            if args.install:
                candidate=release()
                if candidate is not None: install(phone,candidate)
            version,_=phone.installed()
            previous={}
            if STATE.exists():
                try: previous=json.loads(STATE.read_text())
                except (OSError,ValueError): pass
            key=args.serial
            if not args.watch or previous.get(key)!=version:
                result=smoke(phone,version)
                phone.report(version,result)
                if result["launch"]!="BLOCKED":
                    previous[key]=version;STATE.write_text(json.dumps(previous))
        except (RuntimeError, subprocess.SubprocessError, OSError, ValueError):
            # Do not print exception output: ADB errors could contain arbitrary private text.
            print("Runner blocked: verify ADB connection, unlocked screen, network and installed app.",flush=True)
            if not args.watch: return 1
        if not args.watch: return 0
        time.sleep(600)

if __name__=="__main__":
    raise SystemExit(main())
