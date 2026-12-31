// Graba un video: node hacer.mjs <video de videos.json> <carpeta de trabajo> <salida.mp4 | t1,t2,...>  (con tiempos solo saca esas imágenes)
import http from 'http';import fs from 'fs';import path from 'path';import {spawn,execFileSync} from 'child_process'
const dir=import.meta.dirname,V=process.argv[2],work=path.resolve(process.argv[3]),arg=process.argv[4],only=arg.endsWith('.mp4')?null:arg.split(',').map(Number),FPS=30,N=6
const J=JSON.parse(fs.readFileSync(dir+'/videos.json','utf8')),END=J.videos[V].lista.reduce((s,k)=>s+J.escenas[k].dur,0)
const frames=only??Array.from({length:Math.round(FPS*END)},(_,i)=>i/FPS);fs.rmSync(work+'/f',{recursive:true,force:true});fs.mkdirSync(work+'/f',{recursive:true})
const srv=http.createServer((q,r)=>{const f=path.join(dir,path.basename(q.url.split('?')[0]));fs.existsSync(f)?r.end(fs.readFileSync(f)):r.writeHead(404).end()}).listen(0,'127.0.0.1');await new Promise(r=>srv.on('listening',r))
const url=`http://127.0.0.1:${srv.address().port}/index.html?v=${V}`,chrome='C:/Program Files/Google/Chrome/Application/chrome.exe'
async function worker(w){const pr=`${work}/perfil${w}`,p=spawn(chrome,['--headless=new','--remote-debugging-port=0',`--user-data-dir=${pr}`,'--no-first-run','--hide-scrollbars','--window-size=1080,1920',url],{stdio:['ignore','ignore','pipe']})
  const port=await new Promise(r=>p.stderr.on('data',d=>{const m=/127\.0\.0\.1:(\d+)/.exec(d);m&&r(m[1])}));let tab;while(!tab){tab=(await(await fetch(`http://127.0.0.1:${port}/json`)).json()).find(x=>x.type=='page'&&x.url==url);tab||await new Promise(r=>setTimeout(r,100))}
  const ws=new WebSocket(tab.webSocketDebuggerUrl);await new Promise(r=>ws.onopen=r);let id=0;const wait={};ws.onmessage=e=>{const m=JSON.parse(e.data);if(m.id){wait[m.id](m);delete wait[m.id]}}
  const cmd=(method,params={})=>new Promise(r=>{wait[++id]=r;ws.send(JSON.stringify({id,method,params}))})
  const js=async e=>{const m=await cmd('Runtime.evaluate',{expression:e,awaitPromise:true,returnByValue:true});if(!m.result)throw Error('sin página');if(m.result.exceptionDetails)throw Error(m.result.exceptionDetails.exception.description);return m.result.result.value}
  for(let n=0;;n++)try{await js('new Promise(r=>{const f=()=>window.ready?ready.then(r):setTimeout(f,50);f()})');break}catch(e){if(n>20)throw e;await new Promise(r=>setTimeout(r,200))}   // la página aún puede estar cargando
  try{for(let i=w;i<frames.length;i+=N){const b=await js(`draw(${frames[i]});document.getElementById('c').toDataURL('image/jpeg',.95)`);fs.writeFileSync(`${work}/f/${String(i).padStart(4,'0')}.jpg`,Buffer.from(b.split(',')[1],'base64'))}}finally{await Promise.race([cmd('Browser.close'),new Promise(r=>setTimeout(r,1500))]);p.kill()}}
await Promise.all(Array.from({length:min(N,frames.length)},(_,w)=>worker(w)));function min(a,b){return a<b?a:b}
srv.close();console.log(frames.length,'cuadros')
if(!only){const run=(c,a)=>execFileSync(c,a,{stdio:['ignore','inherit','inherit']})
  run('ffmpeg',['-v','error','-y','-i',path.resolve(dir,'../../app/src/main/res/raw/celebracion.ogg'),'-ac','1','-ar','44100',work+'/celebracion.wav'])
  run('python',[dir+'/musica.py',V,work+'/celebracion.wav',work+'/musica.wav'])
  run('ffmpeg',['-v','error','-y','-framerate',''+FPS,'-i',work+'/f/%04d.jpg','-i',work+'/musica.wav','-c:v','libx264','-preset','medium','-crf','18','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-shortest','-movflags','+faststart',path.resolve(arg)])}
