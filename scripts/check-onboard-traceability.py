#!/usr/bin/env python3
"""Release metadata gate, not a substitute for running Android checks on the phone."""
from pathlib import Path
import re
import json
import sys
from collections import Counter

root = Path(__file__).resolve().parents[1]
source = (root / 'app/src/main/java/ie/dory/pocket/PhoneSelfTest.java').read_text()
md = (root / 'REQUIREMENTS-TRACEABILITY.md').read_text()
checks = re.findall(r'\bcheck\("([A-Z]+-\d{3})",\s*"([^"\n]+)"', source)
catalog = re.findall(r'\bnames\.put\("([A-Z]+-\d{3})","([^"\n]+)"\);', source)
req_code = dict((i, set(ids.split())) for i, ids in re.findall(r'requirements\.put\("(REQ-\d{3})","([A-Z0-9 -]+)"\.split\(" "\)\);', source))
full_code = set(re.findall(r'"([A-Z]+-\d{3})"', source.split('FULL_ONLY=',1)[1].split('static {',1)[0]))
req_doc, reverse, full_doc = {}, {}, set()
errors = []
for line in md.splitlines():
    if re.match(r'^\| REQ-\d{3} \|', line):
        p = line.split('|'); key=p[1].strip(); ids=re.findall(r'`([A-Z]+-\d{3})`',p[4]); req_doc[key]=set(ids)
        if len(set(ids))!=len(ids) or len(ids)<3 or int(p[3].strip())!=len(ids): errors.append(f'{key}: invalid mapped check count')
    elif re.match(r'^\| [A-Z]+-\d{3} \|', line) and ('Smoke + full' in line or 'Full only' in line or 'Conditional' in line):
        p=line.split('|'); key=p[1].strip(); reverse[key]=set(re.findall(r'REQ-\d{3}',p[4]))
        if 'Full only' in p[3]: full_doc.add(key)
for label,pairs in [('executable checks',checks),('dashboard catalogue',catalog)]:
    dup=[i for i,n in Counter(i for i,_ in pairs).items() if n!=1]
    if dup: errors.append(f'{label}: duplicate IDs {dup}')
if dict(checks)!=dict(catalog): errors.append('Dashboard catalogue and executable IDs/names differ')
if not {f"REQ-{i:03}" for i in range(1,43)}<=set(req_doc) or req_doc!=req_code: errors.append('Requirement matrix and on-device mapping differ or baseline requirements missing')
if full_doc!=full_code: errors.append('Full-only profiles differ')
if set(reverse)!=set(dict(checks)): errors.append('Reverse catalogue and executable IDs differ')
for i, linked in reverse.items():
    if linked != {r for r, ids in req_doc.items() if i in ids}: errors.append(f'{i}: forward and reverse mappings disagree')
if set().union(*req_doc.values()) != set(dict(checks)): errors.append('Unmapped or non-executable check')
if errors: raise SystemExit('\n'.join(errors))
if '--json' in sys.argv:
    print(json.dumps({'requirements':len(req_doc),'checks':len(checks),'full_only':len(full_code),'smoke_eligible':len(checks)-len(full_code),'links':sum(map(len,req_doc.values())),'minimum_checks_per_requirement':min(map(len,req_doc.values()))},sort_keys=True))
else: print(f'Traceability consistent: {len(req_doc)} requirements, {len(checks)} checks, {len(full_code)} full-only, {sum(map(len,req_doc.values()))} links. Device execution NOT verified.')
