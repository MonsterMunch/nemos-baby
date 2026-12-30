/* Original Nemo's Baby procedural ASCII brain. No external requests or libraries. */
(() => {
  const canvas=document.getElementById("ascii-brain");
  if (!canvas) return;
  const ctx=canvas.getContext("2d");
  if (!ctx) return;
  const reduce=matchMedia("(prefers-reduced-motion: reduce)");
  const W=340,H=270, glyphs=".:;+*#%01@";
  let seed=731;
  const rnd=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296;};
  const nodes=[];
  for(let y=-100;y<=100;y+=4.3){
    for(let x=-132;x<=132;x+=4.7){
      const xx=Math.abs(x);
      const outer=((xx-59)/74)**2+((y+15)/79)**2;
      const lower=((xx-49)/57)**2+((y-39)/47)**2;
      const stem=(x/17)**2+((y-76)/23)**2;
      const shape=Math.min(outer,lower,stem);
      const scallop=.10*Math.sin(x*.24+y*.12)+.055*Math.cos(y*.29-x*.18);
      if(shape>1+scallop||(xx<5.5&&y<57)||rnd()>.96)continue;
      const fold=Math.sin(x*.22+3.4*Math.sin(y*.08))+Math.cos(y*.29+2.6*Math.cos(x*.10));
      const depth=Math.max(.12,.32+.55*Math.sqrt(Math.max(0,1-shape))+.18*fold);
      nodes.push({x,y,depth,phase:rnd()*Math.PI*2,glyph:Math.floor(rnd()*glyphs.length)});
    }
  }
  let visible=true, frame=0,last=0;
  function draw(t){
    const dpr=Math.min(devicePixelRatio||1,2);
    const w=Math.max(1,canvas.clientWidth),h=Math.max(1,canvas.clientHeight);
    const pw=Math.round(w*dpr),ph=Math.round(h*dpr);
    if(canvas.width!==pw||canvas.height!==ph){canvas.width=pw;canvas.height=ph;}
    const scale=Math.min(pw/W,ph/H);
    ctx.setTransform(1,0,0,1,0,0);ctx.clearRect(0,0,pw,ph);
    ctx.setTransform(scale,0,0,scale,pw/2,ph/2);
    const halo=ctx.createRadialGradient(0,-9,0,0,-9,150);
    halo.addColorStop(0,"rgba(18,184,255,.10)");halo.addColorStop(.53,"rgba(223,25,251,.045)");halo.addColorStop(1,"rgba(0,0,0,0)");
    ctx.fillStyle=halo;ctx.fillRect(-170,-135,340,270);
    const orbits=[{rx:158,ry:108,rot:-.16,col:"#12b8ff",dir:1},{rx:151,ry:119,rot:.19,col:"#df19fb",dir:-1}];
    for(const o of orbits){
      ctx.lineWidth=.65;ctx.strokeStyle=o.col;ctx.globalAlpha=.27;
      ctx.beginPath();ctx.ellipse(0,0,o.rx,o.ry,o.rot,0,2*Math.PI);ctx.stroke();
      ctx.lineWidth=1.4;ctx.globalAlpha=.7;
      const phase=t*.43*o.dir+(o.dir>0?0:Math.PI);
      ctx.beginPath();ctx.ellipse(0,0,o.rx,o.ry,o.rot,phase,phase+.63);ctx.stroke();
      for(let i=0;i<3;i++){
        const a=phase+i*2.094,px=o.rx*Math.cos(a),py=o.ry*Math.sin(a);
        const x=px*Math.cos(o.rot)-py*Math.sin(o.rot),y=px*Math.sin(o.rot)+py*Math.cos(o.rot);
        ctx.globalAlpha=.9;ctx.fillStyle=i===1?"#ffe62d":o.col;ctx.fillRect(x-1.65,y-1.65,3.3,3.3);
      }
    }
    ctx.font="6.8px ui-monospace, SFMono-Regular, Consolas, monospace";
    ctx.textAlign="center";ctx.textBaseline="middle";
    for(const n of nodes){
      const wave=.5+.5*Math.sin(n.x*.082+n.y*.10-t*2.7+n.phase*.25);
      const ring=.5+.5*Math.cos(Math.hypot(n.x*.91,n.y)*.11-t*3.2);
      const impulse=Math.pow(wave,7)*.54+Math.pow(ring,9)*.26;
      const r=Math.min(255,Math.round((n.x<0?18:223)+35*impulse));
      const g=Math.round((n.x<0?200:50)+35*impulse);
      const b=Math.min(255,Math.round((n.x<0?255:251)));
      ctx.globalAlpha=Math.min(.98,.18+.55*n.depth+.35*impulse);
      ctx.fillStyle=impulse>.69?"#ffe62d":`rgb(${r},${g},${b})`;
      const shift=impulse>.58?Math.floor(t*3+n.phase)%glyphs.length:0;
      ctx.fillText(glyphs[(n.glyph+shift)%glyphs.length],n.x,n.y);
    }
    ctx.globalAlpha=1;
  }
  function tick(ms){frame=0;if(!visible||document.hidden||reduce.matches)return;if(ms-last>35){last=ms;draw(ms*.001);}frame=requestAnimationFrame(tick);}
  function sync(){if(frame)cancelAnimationFrame(frame);frame=0;draw(reduce.matches?0:performance.now()*.001);if(visible&&!document.hidden&&!reduce.matches)frame=requestAnimationFrame(tick);}
  if("ResizeObserver" in window)new ResizeObserver(sync).observe(canvas);
  if("IntersectionObserver" in window)new IntersectionObserver(entries=>{visible=entries[0].isIntersecting;sync();}).observe(canvas);
  document.addEventListener("visibilitychange",sync);
  if(reduce.addEventListener)reduce.addEventListener("change",sync);else if(reduce.addListener)reduce.addListener(sync);
  sync();
})();