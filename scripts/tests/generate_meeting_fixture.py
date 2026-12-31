#!/usr/bin/env python3
"""Generate original two-voice synthetic PCM and exact turn timing using FFmpeg/libflite."""
import gzip, json, pathlib, re, subprocess, tempfile
root=pathlib.Path(__file__).resolve().parents[2]
src=root/'scripts/tests/fixtures/two-speaker-meeting.txt'
out=root/'app/src/androidTest/assets'
out.mkdir(parents=True,exist_ok=True)
pcm=bytearray(b'\0' * 16000) # 500 ms silence
turns=[]
with tempfile.TemporaryDirectory() as tmp:
    path=pathlib.Path(tmp)/'speech.txt'
    for line in src.read_text().splitlines():
        m=re.fullmatch(r'Speaker (\d+): (.+)',line)
        if not m: continue
        speaker=int(m[1]);sentence=m[2];path.write_text(sentence)
        voice='slt' if speaker==1 else 'awb'
        speech=subprocess.check_output(['ffmpeg','-v','error','-f','lavfi','-i',f'flite=textfile={path}:voice={voice}','-ar','16000','-ac','1','-f','s16le','-'])
        start=len(pcm)*1000//32000;pcm.extend(speech);end=len(pcm)*1000//32000
        turns.append(dict(speaker=speaker,startMs=start,endMs=end,text=sentence))
        pcm.extend(b'\0'*22400) # 700 ms gap
(out/'two-speaker.pcm.gz').write_bytes(gzip.compress(pcm,mtime=0))
(out/'two-speaker.json').write_text(json.dumps(dict(sampleRate=16000,format='s16le',synthetic=True,turns=turns),indent=2)+'\n')
