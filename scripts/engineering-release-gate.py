#!/usr/bin/env python3
"""Fail-closed engineering evidence contract. No claim of physical-device validation."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
CONTRACT = ROOT / 'engineering/release-contract.json'
SOURCE = ROOT / 'app/src/main/java/ie/dory/pocket/PhoneSelfTest.java'
REVIEW = {'requirements','defects','adversarial','ai_quality','resilience','performance','privacy','usability','release','device_acceptance'}
FAULT_BASE = {'RAG-001':2,'CHAT-010':2,'BAK-003':5,'UPD-004':2,'DEF-010':1,'DEF-005':1,'DEF-006':5,'ISO-004':4,'LLM-004':6}
APK_NAMES = ('app-release.apk','orak-mobile.apk')
MAX_BYTES = 32_000_000

def must(condition, message):
    if not condition:
        raise SystemExit('ENGINEERING GATE: '+message)

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def git(*args):
    return subprocess.check_output(['git',*args],cwd=ROOT,text=True).strip()

def catalogue():
    source=SOURCE.read_text()
    ids=set(re.findall(r'\bcheck\("([A-Z]+-\d{3})",',source))
    counts={i:int(n) for i,n in re.findall(r'faults\.put\("([A-Z]+-\d{3})",(\d+)\)',source)}
    must(set(counts)<=ids and all(counts.get(i,0)>=n for i,n in FAULT_BASE.items()),'critical controlled-fault catalogue missing or weakened')
    # Require the runtime receipt verifier and the dashboard's separate score.
    must('validFaultMetric(metric,faults)' in source and 'faultsUnmeasured' in source,'fault receipt enforcement missing')
    return ids,counts

def contract(check_git=True, check_issues=False):
    data=json.loads(CONTRACT.read_text());ids,counts=catalogue()
    must(data.get('schema')==1,'unknown contract schema')
    must(set(data.get('review',{}))==REVIEW,'engineering review dimensions missing')
    for key,row in data['review'].items():
        must(isinstance(row.get('evidence'),str) and len(row['evidence'].strip())>=25 and row.get('checks') and set(row['checks'])<=ids,'invalid review evidence: '+key)
    items=data.get('issues',[]);numbers=[item.get('number') for item in items]
    must(items and all(type(n)==int and n>0 for n in numbers) and len(numbers)==len(set(numbers)),'invalid issue list')
    paths=set()
    for item in items:
        must(item.get('checks') and set(item['checks'])<=ids and item.get('paths'),'issue lacks linked checks/paths')
        paths.update(item['paths'])
        if check_issues:
            repo=os.environ['GITHUB_REPOSITORY']
            result=json.loads(subprocess.check_output(['gh','api',f'repos/{repo}/issues/{item["number"]}'],text=True))
            must(result.get('number')==item['number'] and 'pull_request' not in result and len((result.get('body') or '').strip())>=100,'invalid or undocumented GitHub issue')
    changed=[]
    if check_git:
        previous=data.get('previous_release','');must(re.fullmatch(r'android-build-\d+',previous),'previous release tag required')
        tags=git('tag','--list','android-build-*','--merged','HEAD').splitlines()
        tags=[t for t in tags if re.fullmatch(r'android-build-\d+',t)]
        must(tags and previous==max(tags,key=lambda t:int(t.split('-')[-1])),'stale release contract: update previous release tag')
        changed=git('diff','--name-only',previous+'..HEAD').splitlines()
        governed={p for p in changed if p.startswith(('app/','scripts/','.github/workflows/','engineering/')) or p.endswith(('.gradle','gradle.properties'))}
        must(governed and governed<=paths,'unlinked changed build/product files: '+', '.join(sorted(governed-paths)))
        must('engineering/release-contract.json' in changed,'release contract not updated for this batch')
        must(paths<=set(changed),'issue claims unchanged paths: '+', '.join(sorted(paths-set(changed))))
    return data,counts,changed

def main():
    parser=argparse.ArgumentParser();parser.add_argument('mode',choices=['preflight','seal','verify']);parser.add_argument('--directory',default='.');parser.add_argument('--commit',default=os.getenv('GITHUB_SHA'));parser.add_argument('--run',default=os.getenv('GITHUB_RUN_NUMBER'));args=parser.parse_args()
    directory=Path(args.directory);evidence=directory/'engineering-evidence.json'
    if args.mode=='verify':
        must(evidence.is_file(),'missing engineering evidence');record=json.loads(evidence.read_text());data,counts,_=contract(False)
        must(record.get('schema')==1 and record.get('commit')==args.commit and str(record.get('run'))==str(args.run),'evidence not bound to this build')
        must(record.get('contract_sha256')==digest(CONTRACT) and record.get('fault_counts')==counts and record.get('device_verification')=='PENDING_PHYSICAL_DEVICE','evidence contract or device status mismatch')
        must(record.get('issues')==[i['number'] for i in data['issues']] and record.get('review_dimensions')==sorted(REVIEW),'evidence issue/review mismatch')
        must(record.get('ci_status')=='PASSED' and set(record.get('apks',{}))==set(APK_NAMES),'required CI/APK evidence missing')
        for name in APK_NAMES:
            path=directory/name;entry=record['apks'][name]
            must(path.is_file() and 0<path.stat().st_size<=MAX_BYTES and entry=={'bytes':path.stat().st_size,'sha256':digest(path)},'APK evidence mismatch: '+name)
        print('Engineering evidence verified against exact signed artifacts. Physical-device acceptance PENDING.');return
    data,counts,changed=contract(check_issues=args.mode=='preflight')
    subprocess.run(['python3',str(ROOT/'scripts/check-onboard-traceability.py')],check=True)
    if args.mode=='preflight':print('Engineering release contract passed; device acceptance pending.');return
    must(args.commit==git('rev-parse','HEAD') and args.run and str(args.run).isdigit(),'invalid build identity')
    apks={}
    for name in APK_NAMES:
        path=directory/name;must(path.is_file() and 0<path.stat().st_size<=MAX_BYTES,'APK missing or oversize: '+name)
        apks[name]={'bytes':path.stat().st_size,'sha256':digest(path)}
    record={'schema':1,'commit':args.commit,'run':int(args.run),'previous_release':data['previous_release'],'contract_sha256':digest(CONTRACT),'issues':[i['number'] for i in data['issues']],'review_dimensions':sorted(REVIEW),'changed_files':changed,'fault_counts':counts,'ci_status':'PASSED','device_verification':'PENDING_PHYSICAL_DEVICE','apks':apks}
    evidence.write_text(json.dumps(record,indent=2,sort_keys=True)+'\n');print('Sealed engineering evidence: '+str(evidence))

if __name__=='__main__':main()
