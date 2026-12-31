// Videos verticales de Control TV. El orden de las escenas está en videos.json; draw(t) dibuja el segundo t y hacer.mjs lo graba.
const T='#14B8B0',D='#0B6E6E',M='#E6F8F7',F='#F2FFFD',INK='#12302F',W=1080,H=1920
const g=document.getElementById('c').getContext('2d'),{sin,cos,PI,abs,max,min}=Math
const clamp=(x,a=0,b=1)=>max(a,min(b,x)),mix=(a,b,t)=>a+(b-a)*t,ease=t=>(t=clamp(t),t*t*(3-2*t))
const out=t=>1-(1-clamp(t))**3,back=t=>(t=clamp(t),1+2.7*(t-1)**3+1.7*(t-1)**2)
const at=(t,s,d=.4)=>clamp((t-s)/d)
const img={};const load=n=>new Promise(r=>{const i=new Image;i.onload=r;i.src=n+'.png';img[n]=i})
const save=f=>{g.save();f();g.restore()}
const rr=(x,y,w,h,r)=>{g.beginPath();g.roundRect(x,y,w,h,r)}
const fill=(c,a=1)=>{g.globalAlpha*=a;g.fillStyle=c;g.fill();g.globalAlpha/=a||1}
const text=(s,x,y,size,c,{f='S',w=900,al='center'}={})=>{g.font=`${w} ${size}px ${f}`;g.textAlign=al;g.textBaseline='alphabetic';g.fillStyle=c;g.fillText(s,x,y)}
const grad=(a,b)=>{const q=g.createLinearGradient(0,0,0,H);q.addColorStop(0,a);q.addColorStop(1,b);g.fillStyle=q;g.fillRect(0,0,W,H)}
// Titular: cada línea sube con rebote dentro de su propia franja
let titular=null   // el video puede cambiar el titular de una escena
function head(lines,t,s,c=INK,y=190,size=150){if(titular&&size==150){lines=titular;const q=max(...lines.map(l=>(g.font='900 150px S',g.measureText(l).width)));size=min(150,150*980/q)}
  lines.forEach((l,i)=>{const p=at(t,s+i*.12,.4);if(p<=0)return
  save(()=>{g.beginPath();g.rect(0,y+i*size*.88-size*.9,W,size*1.06);g.clip();text(l,W/2,y+i*size*.88+(1-back(p))*size,size,c)})})}

// ---- El muñequito, igual que en la app (Celebration.kt) ----
const JUMP=1.1,LAND=1.8,celeb={a:[-38,-32,38,32],l:[-13,-13,13,13],n:0},fly={a:[-150,-165,150,165],l:[-28,18,28,-18],n:0}
const run=t=>{const p=t*2*PI/.36,leg=q=>{const u=46*sin(q);return[u,u-18-62*max(0,cos(q))]},arm=q=>{const u=48*sin(q);return[u,u+78]}
  return{a:[...arm(p+PI),...arm(p)],l:[...leg(p),...leg(p+PI)],n:10}}
const mp=(a,b,t)=>({a:a.a.map((v,i)=>mix(v,b.a[i],t)),l:a.l.map((v,i)=>mix(v,b.l[i],t)),n:mix(a.n,b.n,t)})
function limb(x,y,u,l,len,w,c){const k=PI/180,jx=x+sin(u*k)*len,jy=y+cos(u*k)*len;g.strokeStyle=c;g.lineWidth=w;g.lineCap=g.lineJoin='round'
  g.beginPath();g.moveTo(x,y);g.lineTo(jx,jy);g.lineTo(jx+sin(l*k)*len,jy+cos(l*k)*len);g.stroke()}
function player(t,c=D,from=-210,flip=1){const air=clamp((t-JUMP)/(LAND-JUMP))
  const p=t<JUMP?run(t):t<LAND?(air<.6?mp(run(JUMP),fly,ease(air/.35)):mp(fly,celeb,ease((air-.6)/.4))):celeb
  const x=from*(1-clamp(t/JUMP)),b=t<JUMP?-5*abs(sin(t*2*PI/.36)):0,h=-62*4*air*(1-air)
  const spin=air>0&&air<1?cos(2*PI*ease(air)):1,turn=abs(spin)<.45?.45:spin,af=t-LAND,sq=af>=0&&af<.3?1-.12*sin(PI*af/.3):1
  save(()=>{g.translate(20+x,20+b+h);g.translate(90,164);g.scale(turn,sq);g.translate(-90,-164);g.translate(90,106);g.rotate(p.n*PI/180);g.translate(-90,-106)
    const s=t<JUMP?.45:mix(.45,1,ease(air/.4))
    limb(90-9*s,106,p.l[0],p.l[1],26,15,c);limb(90+9*s,106,p.l[2],p.l[3],26,15,c);limb(90-19*s,62,p.a[0],p.a[1],27,13,c)
    save(()=>{const k=mix(.62,1,(s-.45)/.55);g.translate(90,0);g.scale(k,1);g.translate(-90,0)
      g.beginPath();g.moveTo(68,56);g.quadraticCurveTo(90,50,112,56);g.lineTo(105,112);g.lineTo(75,112);g.closePath();g.fillStyle=c;g.fill()
      if(t>=JUMP&&spin>.6){g.translate(90,0);g.scale(flip,1);g.translate(-90,0);g.strokeStyle=M;g.lineWidth=3.4;g.beginPath();g.moveTo(83,69);g.lineTo(98,69);g.lineTo(88,94);g.stroke()}})
    limb(90+19*s,62,p.a[2],p.a[3],27,13,c)
    save(()=>{g.translate(90,40);g.scale(1/abs(turn),1);g.beginPath();g.arc(0,0,13,0,7);g.fillStyle=c;g.fill()})})}
function medal(){g.beginPath();g.arc(110,110,98,0,7);g.fillStyle='rgba(255,255,255,.75)';g.fill();g.strokeStyle='rgba(20,184,176,.4)';g.lineWidth=2;g.stroke()
  g.beginPath();[[58,58],[166,58],[166,72],[118,170],[92,170],[136,82],[58,82]].forEach(([x,y],i)=>i?g.lineTo(x,y):g.moveTo(x,y));g.closePath();fill(T,.24)}
function heart(x,y,s,c,r=0){save(()=>{g.translate(x,y);g.rotate(r);g.scale(s,s);g.beginPath();g.moveTo(0,.35);g.bezierCurveTo(-.9,-.25,-.5,-.95,0,-.5);g.bezierCurveTo(.5,-.95,.9,-.25,0,.35);g.fillStyle=c;g.fill()})}

// ---- Televisor y celular ----
const TV={x:110,y:400,w:860,h:484}
const tiles=[];for(let r=0;r<2;r++)for(let c=0;c<4;c++)tiles.push({x:44+c*198,y:150+r*156,w:180,h:134})
const cols=[['#17C3BA','#0B6E6E'],['#8FE3DC','#14B8B0'],['#0F8E8B','#064444'],['#BFEFEA','#4CCFC6']]
function icon(k,x,y,s){g.fillStyle=g.strokeStyle='#fff';g.lineWidth=s*.12;g.lineCap=g.lineJoin='round';g.beginPath()
  if(k==0){g.moveTo(x-s*.3,y-s*.4);g.lineTo(x+s*.45,y);g.lineTo(x-s*.3,y+s*.4);g.closePath();g.fill()}
  else if(k==1){g.arc(x,y,s*.45,0,7);g.stroke();g.beginPath();for(let i=0;i<5;i++)g.lineTo(x+sin(i*2*PI/5)*s*.2,y-cos(i*2*PI/5)*s*.2);g.closePath();g.fill()}
  else if(k==2){g.arc(x-s*.25,y+s*.3,s*.16,0,7);g.arc(x+s*.3,y+s*.2,s*.16,0,7);g.fill();g.beginPath();g.moveTo(x-s*.1,y+s*.3);g.lineTo(x-s*.1,y-s*.35);g.lineTo(x+s*.45,y-s*.45);g.lineTo(x+s*.45,y+s*.2);g.stroke()}
  else heart(x,y+s*.12,s*.95,'#fff')}
function tv(ui,p=1){save(()=>{g.translate(0,(1-back(p))*-1000)
  g.shadowColor='rgba(6,60,60,.35)';g.shadowBlur=60;g.shadowOffsetY=26;rr(TV.x-16,TV.y-16,TV.w+32,TV.h+32,26);g.fillStyle='#0A2B2B';g.fill();g.shadowColor='transparent'
  rr(TV.x+300,TV.y+TV.h+16,260,12,6);g.fillStyle='#0A2B2B';g.fill()
  rr(TV.x,TV.y,TV.w,TV.h,14);g.clip();g.translate(TV.x,TV.y);g.fillStyle='#06302F';g.fillRect(0,0,TV.w,TV.h);ui()})}
function homeUI(sel,open=0,label='Hoy para ti'){text(label,44,98,50,'#fff',{al:'left',w:800})
  tiles.forEach((b,i)=>{const on=i===sel,k=on?1.09:1;save(()=>{g.translate(b.x+b.w/2,b.y+b.h/2);g.scale(k,k);const q=g.createLinearGradient(-90,-60,90,60);cols[(i*3+(i>>2))%4].forEach((c,j)=>q.addColorStop(j,c))
    rr(-b.w/2,-b.h/2,b.w,b.h,14);g.fillStyle=q;g.fill();if(on){g.strokeStyle='#fff';g.lineWidth=6;g.stroke()}icon((i*3+(i>>2))%4,0,0,56)})})
  if(open>0){const b=tiles[sel],e=out(open);save(()=>{const x=mix(b.x,0,e),y=mix(b.y,0,e),w=mix(b.w,TV.w,e),h=mix(b.h,TV.h,e);rr(x,y,w,h,mix(14,0,e));const q=g.createLinearGradient(0,0,TV.w,TV.h);q.addColorStop(0,'#17C3BA');q.addColorStop(1,'#064444');g.fillStyle=q;g.fill();icon((sel*3+(sel>>2))%4,x+w/2,y+h/2,mix(56,190,e))})}}
function finger(x,y,down){save(()=>{g.beginPath();g.arc(x,y,mix(34,26,down),0,7);g.fillStyle=`rgba(11,110,110,${mix(.22,.5,down)})`;g.fill();g.strokeStyle='#fff';g.lineWidth=4;g.stroke()})}
function ripple(x,y,p){if(p<=0||p>=1)return;g.beginPath();g.arc(x,y,30+70*out(p),0,7);g.strokeStyle=`rgba(20,184,176,${1-p})`;g.lineWidth=8*(1-p)+1;g.stroke()}
const PW=430,K=PW/1080,PX=(W-PW)/2,PY=926
// over(dibuja) usa las coordenadas de la captura real (1080x2400)
function phone(n,over,{s=1,dy=0}={}){save(()=>{const cx=W/2,cy=PY+K*1200;g.translate(cx,cy+dy);g.scale(s,s);g.translate(-cx,-cy)
  g.shadowColor='rgba(6,60,60,.35)';g.shadowBlur=70;g.shadowOffsetY=30;rr(PX-14,PY-14,PW+28,K*2400+28,56);g.fillStyle='#0A2B2B';g.fill();g.shadowColor='transparent'
  save(()=>{rr(PX,PY,PW,K*2400,44);g.clip();g.translate(PX,PY);g.scale(K,K);g.drawImage(img[n],0,0);over&&over()})})}
const cursor=(x,y,s=1)=>save(()=>{g.translate(x,y);g.scale(s,s);g.beginPath();[[0,0],[0,46],[11,36],[19,54],[28,50],[20,33],[35,33]].forEach(([a,b],i)=>i?g.lineTo(a,b):g.moveTo(a,b));g.closePath();g.fillStyle='#fff';g.strokeStyle='#06302F';g.lineWidth=5;g.lineJoin='round';g.stroke();g.fill()})
function lines(c,a){save(()=>{g.globalAlpha=a;g.strokeStyle=c;g.lineWidth=5;g.strokeRect(60,60,W-120,H-120);g.beginPath();g.moveTo(60,H/2);g.lineTo(W-60,H/2);g.moveTo(W/2+190,H/2);g.arc(W/2,H/2,190,0,7);g.stroke();g.strokeRect(W/2-250,60,500,220);g.strokeRect(W/2-250,H-280,500,220)})}

// Agranda un trozo de la captura; over usa las mismas coordenadas que en phone()
function lupa(n,x,y,w,h,Y,p,over){if(p<=0)return;const k=960/w,e=back(p);save(()=>{g.globalAlpha=clamp(p*2);g.translate(540,Y+h*k/2);g.scale(e,e);g.translate(-480,-h*k/2)
  g.shadowColor='rgba(6,60,60,.45)';g.shadowBlur=60;g.shadowOffsetY=22;rr(0,0,960,h*k,44);g.fillStyle='#fff';g.fill();g.shadowColor='transparent'
  save(()=>{g.clip();g.scale(k,k);g.translate(-x,-y);g.drawImage(img[n],0,0);over&&over()});rr(0,0,960,h*k,44);g.strokeStyle=T;g.lineWidth=7;g.stroke()})}
function mic(x,y,s){save(()=>{g.translate(x,y);g.scale(s/34,s/34);g.fillStyle=g.strokeStyle='#fff';rr(-6,-19,12,24,6);g.fill();g.lineWidth=4;g.lineCap='round';g.beginPath();g.arc(0,-2,12,0,PI);g.moveTo(0,10);g.lineTo(0,18);g.stroke()})}
function tap(t,T0,x,y){save(()=>{g.translate(x,y);g.scale(2,2);ripple(0,0,(t-T0)/.45);if(abs(t-T0)<.3)finger(0,0,clamp(1-abs(t-T0)/.12))})}
// El dedo viaja de un toque al siguiente
function move(t,P){let p=P[0];for(const q of P)if(t>q[0]-.25)p=q;const o=P[max(0,P.indexOf(p)-1)],m=ease((t-(p[0]-.25))/.2);save(()=>{g.globalAlpha=at(t,P[0][0]-.4,.2);g.translate(mix(o[1],p[1],m),mix(o[2],p[2],m));g.scale(2,2);finger(0,0,clamp(1-abs(t-p[0])/.12))})}
function wave(t,a,b){save(()=>{g.globalAlpha=min(at(t,a,.15),1-at(t,b,.2));const k=back(at(t,a,.3));g.translate(180,1230);g.scale(k,k);rr(-150,-85,300,170,50);g.fillStyle=D;g.fill();g.beginPath();g.moveTo(90,50);g.lineTo(178,112);g.lineTo(30,80);g.fill()
  for(let i=0;i<9;i++){const h=18+42*abs(sin(t*13+i*1.7));rr(-105+i*24,-h,12,h*2,6);g.fillStyle='#fff';g.fill()}})}
function search(txt,t,p,vacio='Buscar'){rr(44,50,772,92,46);g.fillStyle='#fff';g.fill();g.strokeStyle=D;g.lineWidth=8;g.lineCap='round';g.beginPath();g.arc(98,92,17,0,7);g.moveTo(111,105);g.lineTo(122,116);g.stroke()
  text(txt||vacio,150,112,50,txt?INK:'#8aa5a3',{f:'R',w:500,al:'left'});if(txt&&(t*2|0)%2==0){g.fillStyle=T;g.fillRect(156+g.measureText(txt).width,68,5,56)}
  for(let i=0;i<3;i++){const q=g.createLinearGradient(0,190,0,430);cols[i].forEach((c,j)=>q.addColorStop(j,c));save(()=>{g.globalAlpha=p?clamp(p*1.6-i*.2):.18;g.translate(0,p?(1-out(p))*50:0);rr(44+i*264,190,244,240,16);g.fillStyle=p?q:'#2a5a59';g.fill();if(p)icon([2,0,3][i],166+i*264,310,96)})}}

const vol=(v,on)=>{rr(TV.w-64,110,26,264,13);fill('#fff',.3);rr(TV.w-64,110+264*(1-v),26,264*v,13);g.fillStyle=on?'#5AD6CE':'#fff';g.fill();if(on)text('+',TV.w-51,96,76,'#fff')}
const senal=n=>{g.fillStyle='#fff';g.fillRect(48,608,620,70);text(`Subir volumen: señal ${n} de 6`,53,657,40,D,{f:'R',w:600,al:'left'})}
const aviso=(s,t,s0)=>save(()=>{const k=back(at(t,s0,.3));g.translate(430,240);g.scale(k,k);rr(-240,-70,480,140,40);g.fillStyle='rgba(4,40,40,.88)';g.fill();text(s,0,28,84,'#fff')})
const listo=(s,t,s0)=>{const k=back(at(t,s0,.35));save(()=>{g.translate(430,200);g.scale(k,k);g.beginPath();g.arc(0,0,92,0,7);g.fillStyle=T;g.fill();g.strokeStyle='#fff';g.lineWidth=20;g.lineCap=g.lineJoin='round';g.beginPath();g.moveTo(-40,4);g.lineTo(-10,34);g.lineTo(44,-30);g.stroke()});text(s,430,400,96,'#fff')}

// ---- Escenas ----
function sofa(t){ // busca debajo de los cojines y no hay nada
  const y=1270;g.fillStyle='rgba(0,0,0,.18)';g.beginPath();g.ellipse(540,y+352,430,26,0,0,7);g.fill()
  rr(190,y-190,700,330,70);g.fillStyle='#0F8E8B';g.fill()
  ;[250,790].forEach(x=>{rr(x-20,y+300,44,50,10);g.fillStyle='#042f2f';g.fill()})
  rr(180,y+120,720,190,40);g.fillStyle='#0A5F5F';g.fill()
  ;[0,1].forEach(i=>{const s=1+i*.75,p=sin(PI*clamp((t-s)/.7));save(()=>{g.translate(225+i*320+(i?310:0),y+130);g.rotate((i?1:-1)*p*.55);g.translate(-(i?310:0),0)
    rr(0,-52,310,96,30);g.fillStyle='#5AD6CE';g.fill()})
    if(p>.2)save(()=>{g.globalAlpha=clamp((p-.2)*3);text('?',(i?620:460),y-40-p*110,170,'#fff')})})
  rr(110,y-20,130,330,56);g.fillStyle='#12A19A';g.fill();rr(840,y-20,130,330,56);g.fill()}
const E={
sofa:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);head(['¿DÓNDE ESTÁ','EL CONTROL?'],t,.1,'#fff',420,208);sofa(t);head(['¿Otra vez?'],t,2.35,'#8FE3DC',880,120)}},
intro:{s:3.2,d(t){const u=t-3.2;grad('#FFFFFF','#BFECE7');lines(T,.13);const a=u-LAND
  save(()=>{const sh=a>0&&a<.35?(.35-a)*60*sin(a*70):0;g.translate(540,860+sh);g.scale(3.9,3.9);g.translate(-110,-110);medal()
    if(a>0&&a<.7){g.beginPath();g.arc(110,110,98+70*a,0,7);g.strokeStyle=`rgba(20,184,176,${.6*(1-a/.7)})`;g.lineWidth=5;g.stroke()}player(u)})
  if(a>0)for(let i=0;i<26;i++){const q=i*2.4,r=out(a/1.2)*(380+i*37%330);save(()=>{g.globalAlpha=clamp(1.7-a);g.translate(540+cos(q)*r,860+sin(q)*r+a*a*120);g.rotate(q+a*5);g.fillStyle=[T,D,'#8FE3DC','#fff'][i%4];g.fillRect(-13,-7,26,14)})}
  if(a>0)save(()=>{const k=mix(1.7,1,out(a/.22));g.globalAlpha=clamp(a/.1);g.translate(540,1530);g.scale(k,k);text('CONTROL TV',0,0,250,INK)})
  if(a>.5)save(()=>{g.globalAlpha=at(a,.5,.3);text('Tu tele, en tu mano.',540,1640,58,D,{f:'R',w:600})})}},
botones:{s:7,d(t){grad('#F2FFFD','#CDF1ED');head(['TU CELULAR','ES EL CONTROL'],t,7.1)
  const n=[8.5,9,9.5].filter(x=>t>=x).length,sel=[0,1,2,6][n],vol=[10.75,11].filter(x=>t>=x).length
  tv(()=>{homeUI(sel,at(t,10,.35));if(t>10.7){rr(TV.w-64,110,26,264,13);fill('#fff',.3);const v=.45+.18*vol;rr(TV.w-64,110+264*(1-v),26,264*v,13);g.fillStyle='#fff';g.fill()}},at(t,7.7,.5))
  const taps=[[8.5,781,681],[9,781,681],[9.5,540,921],[10,540,681],[10.75,871,1529],[11,871,1529]]
  const z=ease(at(t,7.5,.5));phone('control',()=>{
    g.fillStyle='#F2FFFD';g.fillRect(430,1476,220,54);text('Vol '+(20+vol*2),540,1521,46,D,{f:'R',w:700})
    let p=taps[0];for(const q of taps)if(t>q[0]-.22)p=q
    const i=taps.indexOf(p),o=taps[max(0,i-1)],m=ease((t-(p[0]-.22))/.18);g.save();taps.forEach(q=>{g.save();g.translate(q[1],q[2]);g.scale(2,2);ripple(0,0,(t-q[0])/.45);g.restore()});
    g.globalAlpha=at(t,8.1,.2);g.translate(mix(o[1],p[1],m),mix(o[2],p[2],m));g.scale(2,2);finger(0,0,clamp(1-abs(t-p[0])/.12));g.restore()},{s:mix(1.55,1,z),dy:mix(-240,0,z)+(1-out(at(t,7,.4)))*900})}},
mouse:{s:11.5,d(t){grad('#F2FFFD','#CDF1ED');head(['MUEVE LA FLECHA','CON UN DEDO'],t,11.6)
  const k=[[12.1,430,250],[12.8,700,120],[13.4,150,170],[14.1,640,390],[14.5,530,372]];let x=430,y=250
  for(let i=1;i<k.length;i++){const[a,x0,y0]=k[i-1],[b,x1,y1]=k[i];if(t>=a){const e=ease((t-a)/(b-a));x=mix(x0,x1,e);y=mix(y0,y1,e)}}
  const hit=tiles.findIndex(b=>x>b.x&&x<b.x+b.w&&y>b.y&&y<b.y+b.h)
  tv(()=>{homeUI(hit,at(t,14.75,.35));if(t<15.05){save(()=>{g.translate(x,y);ripple(0,0,(t-14.75)/.4)});cursor(x,y,1.35)}})
  phone('tactil',()=>{const fx=130+x/860*820,fy=580+y/484*1080;g.save();g.translate(fx,fy);g.scale(2.3,2.3);ripple(0,0,(t-14.75)/.45);finger(0,0,t<14.6?.6:clamp(1-abs(t-14.75)/.12));g.restore()})}},
escribir:{s:16,d(t){grad('#F2FFFD','#CDF1ED');head(['ESCRIBE','SIN SUFRIR'],t,16.1)
  const s1='goles del 7',n=clamp(Math.floor((t-16.75)/.125)+1,0,s1.length),sent=t>=18.5
  tv(()=>search(sent?s1:'',t,at(t,18.5,.35)))
  phone('teclado',()=>{g.fillStyle='#fff';g.fillRect(70,392,930,220);text(sent?'':s1.slice(0,n)||'Escribe o dicta',95,460,46,n?INK:'#53615F',{f:'R',w:400,al:'left'})
    if(n&&!sent){rr(54,980,972,146,73);g.fillStyle=T;g.fill();text('Escribir en el TV',540,1069,44,'#06302F',{f:'R',w:600})}
    if(n&&t<18.2){const c=s1[n-1],rows=['qwertyuiop','asdfghjkl','zxcvbnm'],x0=[58,112,218],yy=[1711,1867,2023];let kx=592,ky=2180,w=410
      rows.forEach((r,i)=>{const j=r.indexOf(c=='7'?'u':c);if(j>=0){kx=x0[i]+j*106.5;ky=yy[i];w=96}})
      const a=clamp(1-((t-16.75)%.125)/.125);rr(kx-w/2,ky-64,w,128,18);fill(T,.35+.5*a);if(c!=' ')text(c,kx,ky+22,66,'#fff',{f:'R',w:600})}tap(t,18.5,540,1053)})}},
voz:{s:0,d(t){grad('#F2FFFD','#CDF1ED');head(['HÁBLALE','A YOUTUBE'],t,.1)
  const frase=['música','de','los','ochenta'],k=clamp(Math.floor((t-1.55)/.36)+1,0,4),dicho=frase.slice(0,k).join(' '),on=t>1&&t<3
  tv(()=>{search(dicho,t,at(t,3.25,.35),t<3.1?'Te escucho…':'');save(()=>{const p=t<3.1?.5+.5*sin(t*9):0;g.translate(756,96);g.beginPath();g.arc(0,0,34+p*14,0,7);g.fillStyle='rgba(20,184,176,.35)';g.fill();g.beginPath();g.arc(0,0,33,0,7);g.fillStyle=T;g.fill();mic(0,0,34)})
    const o=at(t,4.1,.4);if(o){const e=out(o);save(()=>{rr(mix(44,0,e),mix(190,0,e),mix(244,TV.w,e),mix(240,TV.h,e),mix(16,0,e));const q=g.createLinearGradient(0,0,TV.w,TV.h);q.addColorStop(0,'#17C3BA');q.addColorStop(1,'#064444');g.fillStyle=q;g.fill();icon(2,mix(166,TV.w/2,e),mix(310,TV.h/2,e),mix(96,190,e))})}})
  const im=on?'hablando':t<1?'espera':'control',dedo=()=>{if(t>.7&&t<3.2)save(()=>{g.translate(930,1160);g.scale(1.6,1.6);finger(0,0,on?1:0)})}
  phone(im,()=>save(()=>{g.translate(540,1160);g.scale(2,2);if(on)[0,1,2].forEach(i=>ripple(0,0,((t-1)*1.2+i/3)%1))}));lupa(im,30,1068,1020,186,1500,min(at(t,.25,.3),1-at(t,3.4,.2)),dedo)
  if(t>1.1&&t<3.2)wave(t,1.1,3)}},
apps:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=3;if(b)titular=null;b?head(['Y CAMBIA','DE CANAL'],t,3):head(['TUS APPS','CON UN TOQUE'],t,.1)
  const A=[[.9,'YouTube',290,1367,0],[1.6,'Netflix',790,1367,2],[2.3,'Disney+',790,1550,1]],C=[3.4,3.9,4.4]
  tv(()=>{if(b){const n=6+C.filter(x=>t>=x).length,last=C.filter(x=>t>=x).pop()??3,q=g.createLinearGradient(0,0,TV.w,TV.h);cols[n%4].forEach((c,j)=>q.addColorStop(j,c));g.fillStyle=q;g.fillRect(0,0,TV.w,TV.h);icon([3,1,2,0][n-6],TV.w/2,TV.h/2+20,190)
      rr(TV.w-196,36,150,110,20);g.fillStyle='rgba(4,40,40,.75)';g.fill();text(n,TV.w-121,120,96*(1+.25*(1-at(t,last,.2))),'#fff')}
    else{homeUI(-1,0);A.forEach(([s,n,,,c])=>{const p=out(at(t,s+.05,.3));if(p>0)save(()=>{const w=TV.w*p,h=TV.h*p;rr((TV.w-w)/2,(TV.h-h)/2,w,h,20*(1-p));const q=g.createLinearGradient(0,0,TV.w,TV.h);cols[c].forEach((k,j)=>q.addColorStop(j,k));g.fillStyle=q;g.fill();text(n,TV.w/2,TV.h/2+56,170*p,c==1?'#06302F':'#fff')})})}})
  const P=b?C.map(c=>[c,1000,1870]):A.map(a=>[a[0],a[2]+130,a[3]+28]),dedo=()=>{P.forEach(p=>save(()=>{g.translate(p[1],p[2]);ripple(0,0,(t-p[0])/.45)}));move(t,P)}
  phone('apps');b?lupa('apps',30,1755,1020,180,1560,at(t,3,.3),dedo):lupa('apps',30,1200,1020,440,1290,at(t,.3,.3),dedo)}},
letras:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);head(['¿BUSCAR LETRA','POR LETRA?'],t,.1,'#fff',200,176)
  const camino=[0,1,2,3,4,5,6,13,12,12,19],i=min(10,Math.floor(max(0,t-.3)/.3)),L='abcdefghijklmnñopqrstuvwxyz '
  save(()=>{g.translate(0,110);tv(()=>{rr(44,36,772,76,38);g.fillStyle='#fff';g.fill();text(i>8?'m':'',84,92,50,INK,{f:'R',w:500,al:'left'})
    for(let k=0;k<28;k++){const x=52+(k%7)*110,y=134+Math.floor(k/7)*84,on=k==camino[i];rr(x,y,100,74,12);g.fillStyle=on?'#fff':'rgba(255,255,255,.12)';g.fill();text(L[k],x+50,y+53,48,on?INK:'#fff',{f:'R',w:600})}})})
  save(()=>{g.translate(540,1330);g.scale(2.5,2.5);g.translate(-110,-110);player(9,'#5AD6CE')})
  if(t>2.1)save(()=>{const k=back(at(t,2.1,.3));g.translate(540,1740);g.scale(k,k);text('Tres minutos después…',0,0,84,'#fff',{f:'R',w:600})})}},
titulo:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);head(['CÓMO SE USA'],t,.2,'#fff',830,215);head(['CONTROL TV'],t,.6,'#5AD6CE',1040,215);save(()=>{g.globalAlpha=at(t,.9,.3);text('Paso a paso',540,1190,72,'#BFEFEA',{f:'R',w:600})})}},
conecta:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=2.6,ok=t>=4.8;b?head(['ESCRIBE EL CÓDIGO','QUE SALE EN LA TELE'],t,2.6,INK,180,132):head(['EN EL MISMO WI-FI,','TOCA TU TELE'],t,.1,INK,180,140)
  const cod='4F7C07',n=clamp(Math.floor((t-3.4)/.2)+1,0,6)
  tv(()=>{if(!b)homeUI(0);else if(ok){const k=back(at(t,4.8,.35));save(()=>{g.translate(430,200);g.scale(k,k);g.beginPath();g.arc(0,0,92,0,7);g.fillStyle=T;g.fill();g.strokeStyle='#fff';g.lineWidth=20;g.lineCap=g.lineJoin='round';g.beginPath();g.moveTo(-40,4);g.lineTo(-10,34);g.lineTo(44,-30);g.stroke()});text('¡Conectado!',430,400,96,'#fff')}
    else{text('Código de vinculación',430,150,46,'#BFEFEA',{f:'R',w:500});[...cod].forEach((c,i)=>text(c,130+i*120,320,150,'#fff',{f:'R',w:700}))}})
  const encima=()=>{if(!b){g.fillStyle='#E6F8F7';g.fillRect(256,672,330,54);text('192.168.1.50',262,714,40,D,{f:'R',w:500,al:'left'});tap(t,1.7,760,670)}
    else if(!ok)[125,288,456,619,789,954].forEach((x,i)=>i<n&&text(cod[i],x,628,76,INK,{f:'R',w:700}))}
  phone(ok?'control':b?'codigo':'lista',encima);if(!b)lupa('lista',30,480,1020,310,1400,at(t,.8,.3),encima);else if(!ok)lupa('codigo',30,480,1020,240,1330,at(t,2.9,.3),encima)}},
guia:{s:0,d(t){grad('#F2FFFD','#CDF1ED');head(['¿QUIERES EL MOUSE?','SIGUE LA GUÍA'],t,.1,INK,180,132)
  const n=clamp(Math.floor(t-.5)+1,1,7);tv(()=>{text('Paso',430,130,64,'#BFEFEA',{f:'R',w:500});text(n+' de 7',430,310,200,'#fff');for(let i=0;i<7;i++){g.beginPath();g.arc(190+i*80,404,24,0,7);g.fillStyle=i<n?T:'rgba(255,255,255,.18)';g.fill()}})
  phone('guia'+n);lupa('guia'+n,20,330,1040,[770,620,770,840,770,770,770][n-1],1150,at(t,.6,.3))}},
ayuda:{s:0,d(t){grad('#F2FFFD','#CDF1ED');head(['¿UNA DUDA?','ABRE AYUDA'],t,.1);tv(()=>{const k=back(at(t,.4,.4));save(()=>{g.translate(430,210);g.scale(k,k);text('?',0,90,300,'#5AD6CE')});text('El manual viene en la app',430,420,58,'#fff',{f:'R',w:600})})
  phone(t<1.75?'ayuda':'gestos',()=>tap(t,1.6,540,1710))}},
lista:{s:21.5,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);
  [['ANDROID TV',21.5],['Y GOOGLE TV',21.75],['SIN CUENTAS',22.5],['SIN ANUNCIOS',23.5],['SOLO TU WI-FI',24.5]].forEach(([l,s],i)=>{const p=t-s;if(p<0)return
    const a=[600,790,1080,1280,1480][i];save(()=>{const k=mix(1.5,1,out(p/.2));g.globalAlpha=clamp(p/.08);g.translate(540,a);g.scale(k,k);text(l,0,0,i<2?208:190,i<2?'#fff':'#5AD6CE')})})
  save(()=>{g.globalAlpha=at(t,21.5,.3);text('Para tu televisor',540,370,70,'#BFEFEA',{f:'R',w:600})})}},
// Infrarrojo. vol dibuja el volumen de la tele; señal cambia el número de la captura.
irtitulo:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);head(['¿TU TELE NO','TIENE WI-FI?'],t,.2,'#fff',760,215);head(['USA INFRARROJO'],t,1.1,'#5AD6CE',1170,172);save(()=>{g.globalAlpha=at(t,1.9,.3);text('Tu celular necesita emisor infrarrojo.',540,1320,48,'#BFEFEA',{f:'R',w:600});text('Muchos Xiaomi, Redmi y POCO lo tienen.',540,1390,48,'#BFEFEA',{f:'R',w:600})})}},
irapunta:{s:0,d(t){grad('#F2FFFD','#CDF1ED');head(['APUNTA CON EL','BORDE DE ARRIBA'],t,.1);tv(()=>homeUI(0))
  phone('irprueba',null,{dy:290});for(let i=0;i<4;i++){const p=(t*.9+i/4)%1;save(()=>{g.globalAlpha=at(t,.6,.3)*sin(PI*p);g.strokeStyle=T;g.lineWidth=13;g.lineCap='round';g.beginPath();g.arc(540,1216,50+p*250,-PI*.68,-PI*.32);g.stroke()})}
  save(()=>{const k=back(at(t,1.4,.35));g.translate(540,1640);g.scale(k,k);rr(-430,-92,860,184,60);g.fillStyle=D;g.fill();text('A uno o dos metros',0,-8,66,'#fff',{f:'R',w:700});text('Tele encendida y con sonido',0,58,48,'#BFEFEA',{f:'R',w:500})})}},
iragrega:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=2.7;b?head(['ELIGE','TU MARCA'],t,2.7):head(['TOCA «AGREGAR','POR INFRARROJO»'],t,.1);tv(()=>homeUI(0))
  const f=()=>{if(b)return tap(t,4.2,760,1817);g.fillStyle=M;g.fillRect(256,752,330,50);text('192.168.1.50',262,790,38,D,{f:'R',w:500,al:'left'});tap(t,1.8,760,1187)};phone(b?'irmarcas':'irlista',f);b?lupa('irmarcas',30,1560,1020,380,1290,at(t,3,.3),f):lupa('irlista',30,1090,1020,360,1290,at(t,.6,.3),f)
  if(b)save(()=>{g.globalAlpha=at(t,3.4,.3);rr(60,1745,960,110,55);g.fillStyle=D;g.fill();text('¿No está? Toca «No encuentro mi marca»',540,1816,46,'#fff',{f:'R',w:600})})}},
irprueba:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=1.8,sube=t>=5.2;sube?head(['¿SUBIÓ? TOCA','«¡RESPONDIÓ!»'],t,5.2):head(['LA APP PRUEBA','UNA POR UNA'],t,.1)
  tv(()=>{homeUI(0);vol(sube?.45+.12*out((t-5.2)/.3):.45,sube)});const n=clamp(Math.floor((t-1.8)/.75)+1,1,6)
  const f=()=>{if(b){senal(n);g.fillStyle='#fff';g.fillRect(50,692,980,38);rr(53,706,974,12,6);g.fillStyle=M;g.fill();rr(53,706,974*n/6,12,6);g.fillStyle=T;g.fill();tap(t,6.4,760,985)}else tap(t,1.2,820,965)}
  phone(b?'irauto':'irprueba',f);b?lupa('irauto',30,600,1020,480,1240,1,f):lupa('irprueba',30,600,1020,460,1240,at(t,.4,.3),f)}},
irvuelve:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const v=t>=3.2;head(['SI SE PASÓ,','VUELVE UNA ATRÁS'],t,.1);tv(()=>{homeUI(0);vol(v?.57+.12*out((t-3.2)/.3):.57,v);if(t>1.3&&t<2.6)aviso('No cambió',t,1.4)})
  const f=()=>{senal(v?5:6);move(t,[[1.2,760,1267],[3,760,1451],[5,760,899]]);[[1.2,1267],[3,1451],[5,899]].forEach(([s,y])=>save(()=>{g.translate(760,y);g.scale(2,2);ripple(0,0,(t-s)/.45)}))}
  phone('irresp',f);lupa('irresp',30,600,1020,940,985,at(t,.3,.3),f)}},
irguarda:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=2;b?head(['¡YA TIENES','TU CONTROL!'],t,2):head(['PONLE NOMBRE','Y GUÁRDALO'],t,.1);tv(()=>{b?listo('¡Guardado!',t,2):homeUI(0)})
  const f=()=>b||tap(t,1.5,760,977);phone(b?'ircontrol':'irlisto',f);if(!b)lupa('irlisto',30,440,1020,630,1190,at(t,.3,.3),f)}},
irarregla:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const a=t<2,b=t>=2&&t<3.8,ok=t>=5;ok?head(['¿FUNCIONÓ?','TOCA «SÍ»'],t,5):a?head(['¿FALLA UN BOTÓN?','ENTRA EN AYUDA'],t,.1,INK,180,132):head(['ELIGE EL QUE FALLA','Y PRUEBA OTRO'],t,2,INK,180,132)
  tv(()=>{ok?listo('OK funciona',t,5):homeUI(1)});const im=a?'irayuda':b?'irbotones':'irok',f=()=>a?tap(t,1.4,760,653):b?tap(t,3.2,760,457):tap(t,6.4,800,1017)
  phone(im,f);a?lupa(im,30,560,1020,380,1290,at(t,.4,.3),f):b?lupa(im,30,360,1020,380,1290,1,f):lupa(im,30,700,1020,540,1190,1,f)}},
irnada:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);head(['¿NINGUNA','RESPONDE?'],t,.1,'#fff',430,215)
  ;[['Acércate y repite',''],['Prueba otras marcas','muchas comparten señales'],['Sigue otro día','la app recuerda dónde ibas'],['¿Es Android TV?','conéctala por Wi-Fi']].forEach(([l,m],i)=>{const p=at(t,1+i*1.1,.3);if(p<=0)return;save(()=>{g.globalAlpha=p;g.translate((1-out(p))*120,0);const y=860+i*215;g.beginPath();g.arc(170,y-24,52,0,7);g.fillStyle=T;g.fill();text(i+1,170,y+2,76,'#06302F');text(l,260,m?y-22:y+2,92,'#fff',{al:'left'});if(m)text(m,260,y+40,46,'#BFEFEA',{f:'R',w:500,al:'left'})})})}},
permiso:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const ok=t>=3.6;head(['ACEPTA DESDE','EL CELULAR'],t,.1);tv(()=>{if(ok)return listo('¡Mouse listo!',t,3.6);const m=t>=1.4,q=t>=2.3
    text('¿Permitir depuración por USB?',60,120,56,'#fff',{al:'left'});rr(60,180,48,48,8);g.strokeStyle=T;g.lineWidth=6;g.stroke();if(m){g.fillStyle=T;g.fill();g.strokeStyle='#fff';g.beginPath();g.moveTo(70,204);g.lineTo(82,217);g.lineTo(100,191);g.stroke()}
    text('Permitir siempre',130,220,44,'#fff',{f:'R',w:q?500:700,al:'left'});rr(60,300,270,100,14);g.fillStyle=q?'#fff':'rgba(255,255,255,.14)';g.fill();text('Permitir',195,367,46,q?INK:'#fff',{f:'R',w:700});text('Cancelar',470,367,46,'#8aa5a3',{f:'R',w:600})})
  const P=[[1.4,540,1903],[2.3,540,2143],[3.4,540,1903]],f=()=>{P.forEach(p=>save(()=>{g.translate(p[1],p[2]);g.scale(2,2);ripple(0,0,(t-p[0])/.45)}));move(t,P)};phone('permiso',f);lupa('permiso',140,1535,800,735,985,at(t,.3,.3),f)}},
// Anuncios por función
flechas:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);const n=min(24,Math.floor(max(0,t-.3)/.115));head(['¿TODO ESTO','PARA ELEGIR ALGO?'],t,.1,'#fff',200,146)
  save(()=>{g.translate(0,110);tv(()=>homeUI([0,1,2,3,7,6,5,4][n%8]))})
  save(()=>{const k=1+.12*(1-at(t,.3+n*.115,.1));g.translate(540,1420);g.scale(k,k);text(n,0,0,430,'#5AD6CE')});text('toques con el control de siempre',540,1540,56,'#BFEFEA',{f:'R',w:600})}},
roto:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);head(['¿SE DAÑÓ','EL CONTROL?'],t,.1,'#fff',330,208)
  const c=at(t,.7,.25),q=c?sin(t*60)*7*(1-at(t,.7,.5)):0;save(()=>{g.translate(540+q,1130);g.rotate(-.12)
    ;[-1,1].forEach(l=>save(()=>{g.translate(0,l*out(c)*44);g.rotate(l*out(c)*.09);g.beginPath();if(l<0){g.moveTo(-500,-600);g.lineTo(500,-600);g.lineTo(500,-40);g.lineTo(70,20);g.lineTo(-20,-50);g.lineTo(-90,30);g.lineTo(-500,-30)}else{g.moveTo(-500,600);g.lineTo(500,600);g.lineTo(500,-40);g.lineTo(70,20);g.lineTo(-20,-50);g.lineTo(-90,30);g.lineTo(-500,-30)}g.closePath();g.clip()
      rr(-150,-430,300,860,80);g.fillStyle='#5AD6CE';g.fill();g.beginPath();g.arc(0,-190,98,0,7);g.fillStyle='#0B6E6E';g.fill();g.beginPath();g.arc(0,-190,40,0,7);g.fillStyle='#BFEFEA';g.fill();g.fillStyle='#0B6E6E'
      ;[[-75,-345],[75,-345]].forEach(([x,y])=>{g.beginPath();g.arc(x,y,28,0,7);g.fill()});for(let r=0;r<4;r++)for(let k=0;k<3;k++){g.beginPath();g.arc(-80+k*80,70+r*85,26,0,7);g.fill()}}))})
  const m=at(t,1.7,.3);if(m)save(()=>{g.globalAlpha=m;text('No compres otro todavía.',540,1760,76,'#fff',{f:'R',w:700})})}},
marcas:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);text(Math.round(633*out(at(t,.1,1))),540,640,460,'#fff');head(['MARCAS INCLUIDAS'],t,.6,'#5AD6CE',800,152)
  ;['LG','Samsung','Riviera','Indurama','Hisense','TCL','Sony','Hyundai'].forEach((n,i)=>{const k=back(at(t,1+i*.13,.3));if(k>0)save(()=>{g.translate(290+(i%2)*500,960+(i>>1)*150);g.scale(k,k);rr(-230,-60,460,120,60);fill('#fff',.12);text(n,0,20,62,'#fff',{f:'R',w:600})})})
  save(()=>{g.globalAlpha=at(t,2,.3);text('Por infrarrojo. Tu celular necesita emisor.',540,1650,48,'#BFEFEA',{f:'R',w:600});text('No todos los modelos responden igual.',540,1718,48,'#BFEFEA',{f:'R',w:600})})}},
lgsamsung:{s:0,d(t){grad('#F2FFFD','#CDF1ED');lines(T,.1);head(['AHORA TAMBIÉN'],t,.1,D,300,130);
  [['LG','Infrarrojo: comprobado','Wi-Fi: en prueba'],['SAMSUNG','Infrarrojo y Wi-Fi: en prueba','Wi-Fi: modelos desde 2016']].forEach(([n,a,b],i)=>{const k=back(at(t,.5+i*.6,.35));if(k<=0)return;save(()=>{g.translate(540,690+i*560);g.scale(k,k)
    g.shadowColor='rgba(6,60,60,.35)';g.shadowBlur=60;g.shadowOffsetY=26;rr(-430,-240,860,470,50);g.fillStyle='#06302F';g.fill();g.shadowColor='transparent';text(n,0,20,230,'#fff');text(a,0,110,52,'#5AD6CE',{f:'R',w:700});text(b,0,176,46,'#BFEFEA',{f:'R',w:500})})})
  save(()=>{g.globalAlpha=at(t,1.9,.3);text('¿Tienes uno? Pruébalo y cuéntanos.',540,1640,56,D,{f:'R',w:700})})}},
sincodigo:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);head(['¿TU TELE NO ESTÁ','EN NINGUNA LISTA?'],t,.1,'#fff',560,148);save(()=>{const k=back(at(t,.5,.4));g.translate(540,1250+sin(t*5)*14);g.scale(k,k);text('?',0,130,560,'#5AD6CE')});if(t>1.4)head(['LA APP LA DESCIFRA'],t,1.4,'#fff',1660,148)}},
busca:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const ok=t>=4.6,n=ok?1287:clamp(Math.floor(1287*ease((t-.5)/4.1)),1,1287);ok?head(['LA TELE AVISA','CUÁL ENTENDIÓ'],t,4.6):head(['EL CELULAR PRUEBA','MILES DE SEÑALES'],t,.1)
  tv(()=>{if(ok)return listo('¡Esa es!',t,4.6);homeUI(0)})
  const f=()=>{g.fillStyle='#fff';g.fillRect(140,395,900,80);text(`Buscando… señal ${n} de 4182`,154,447,44,D,{f:'R',w:600,al:'left'});g.fillStyle='#fff';g.fillRect(40,505,1000,30);rr(53,515,974,11,6);g.fillStyle=M;g.fill();rr(53,515,max(12,974*n/4182),11,6);g.fillStyle=T;g.fill()}
  phone('busca',f,{dy:170});for(let i=0;i<4;i++){const p=(t*1.4+i/4)%1;save(()=>{g.globalAlpha=ok?0:sin(PI*p);g.strokeStyle=T;g.lineWidth=12;g.lineCap='round';g.beginPath();g.arc(540,1110,40+p*170,-PI*.7,-PI*.3);g.stroke()})}
  lupa('busca',30,370,1020,180,1330,at(t,.3,.3),f);save(()=>{g.globalAlpha=at(t,.9,.3);rr(60,1520,960,130,60);g.fillStyle=D;g.fill();text('Con un Android TV o Google TV en tu Wi-Fi',540,1601,44,'#fff',{f:'R',w:600})})}},
aprende:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const n=Math.round(28*out(at(t,.2,1.8)));head(['APRENDE LOS BOTONES','Y TE ARMA EL CONTROL'],t,.1,INK,180,125);tv(()=>{text(n,430,300,300,'#fff');text('botones aprendidos',430,390,60,'#5AD6CE',{f:'R',w:600})})
  phone('ircontrol',()=>{g.fillStyle='#fff';g.fillRect(400,190,280,72);text('Mi tele',540,250,62,INK)});save(()=>{const k=back(at(t,1.6,.35));g.translate(540,1590);g.scale(k,k);rr(-440,-105,880,210,60);g.fillStyle=D;g.fill();text('Caso real: un Blaupunkt',0,-14,64,'#fff',{f:'R',w:700});text('con su control original dañado',0,54,48,'#BFEFEA',{f:'R',w:500})})}},
noaparece:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.07);head(['¿TU TELE','NO APARECE?'],t,.1,'#fff',360,215);const y=1130
  for(let i=1;i<4;i++){g.beginPath();g.arc(540,y,i*125,0,7);g.strokeStyle='rgba(143,227,220,.35)';g.lineWidth=5;g.stroke()}
  save(()=>{g.translate(540,y);g.rotate(t*2.6);for(let i=0;i<24;i++){g.beginPath();g.moveTo(0,0);g.arc(0,0,375,-i*.035-.035,-i*.035);g.closePath();g.fillStyle=`rgba(90,214,206,${.5*(1-i/24)})`;g.fill()}});g.beginPath();g.arc(540,y,22,0,7);g.fillStyle='#fff';g.fill()
  save(()=>{g.globalAlpha=at(t,1,.3);text('No adivines qué pasa.',540,1700,76,'#fff',{f:'R',w:700})})}},
revisa:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=2;b?head(['LA APP REVISA','TU WI-FI'],t,2):head(['TOCA «¿NO APARECE','TU TELEVISOR?»'],t,.1,INK,180,136);tv(()=>{text('?',430,350,330,'#5AD6CE')})
  const f=()=>{if(!b)return tap(t,1.4,700,800);g.fillStyle=M;g.fillRect(652,575,330,64);text('(192.168.1.20)',654,624,40,D,{f:'R',w:600,al:'left'});[[540,672],[672,790],[790,900]].forEach(([y,z],i)=>{const a=1-at(t,2.5+i*.6,.25);if(a>0)save(()=>{g.globalAlpha=a;g.fillStyle=M;g.fillRect(62,y+6,955,z-y-8)})})}
  phone(b?'revisa':'nolista',f);b?lupa('revisa',30,530,1020,385,1300,at(t,2.1,.3),f):lupa('nolista',30,710,1020,180,1320,at(t,.4,.3),f)}},
causa:{s:0,d(t){grad('#F2FFFD','#CDF1ED');const b=t>=2.4;b?head(['Y TE DICE','QUÉ HACER'],t,2.4):head(['TE EXPLICA','LA CAUSA'],t,.1);tv(()=>{const j=ease(at(t,2.8,.8)),x=215+j*110;
    [[x,'Celular'],[860-x,'Tele']].forEach(([u,l],i)=>{const on=j>.95;g.beginPath();g.arc(u,220,mix(120,130,j),0,7);g.strokeStyle=on?'#5AD6CE':i?'#8FE3DC':'#fff';g.lineWidth=8;g.stroke();text(l,u,238,62,'#fff',{f:'R',w:700})});text(j>.95?'El mismo Wi-Fi':'Dos redes distintas',430,430,62,j>.95?'#5AD6CE':'#fff',{f:'R',w:600})})
  phone('causa');lupa('causa',14,930,1052,190,1220,at(t,.4,.3));lupa('causa',36,1455,1008,190,1500,at(t,2.5,.3))}},
honesta:{s:0,d(t){grad('#0B6E6E','#053B3B');lines('#fff',.08);head(['NO HACE MAGIA.'],t,.1,'#fff',840,164);head(['HACE LO POSIBLE.'],t,.9,'#5AD6CE',1020,158);save(()=>{g.globalAlpha=at(t,1.6,.3);text('Y si algo no se puede, te lo dice.',540,1210,60,'#BFEFEA',{f:'R',w:600})})}},
descarga:{s:0,d(t){grad('#FFFFFF','#B4E9E3');lines(T,.12);const a=t-LAND;save(()=>{g.translate(540,560);g.scale(2.9,2.9);g.translate(-110,-110);medal();player(t)})
  if(a>0)for(let i=0;i<26;i++){const q=i*2.4,r=out(a/1.2)*(330+i*37%300);save(()=>{g.globalAlpha=clamp(1.7-a);g.translate(540+cos(q)*r,560+sin(q)*r+a*a*120);g.rotate(q+a*5);g.fillStyle=[T,D,'#8FE3DC','#fff'][i%4];g.fillRect(-13,-7,26,14)})}
  head(['CONTROL TV'],t,.5,INK,1130,250);save(()=>{g.globalAlpha=at(t,1,.3);text('Gratis. Sin anuncios. Sin cuentas.',540,1230,60,D,{f:'R',w:700})})
  save(()=>{const k=back(at(t,1.6,.35))*(1+.025*sin(t*6));g.translate(540,1400);g.scale(k,k);rr(-400,-85,800,170,85);g.fillStyle=T;g.fill();text('Descárgala en GitHub',0,24,68,'#06302F',{f:'R',w:700})})
  save(()=>{g.globalAlpha=at(t,2,.3);text('github.com/BATHBREAKER/control-tv',540,1570,51,INK,{f:'R',w:700});text('Para celulares con Android 8 o superior',540,1650,42,D,{f:'R',w:500})})}},
final:{s:25.5,d(t){const u=t-25.7;grad('#FFFFFF','#B4E9E3');lines(T,.12);const a=u-LAND
  if(a>0)for(let i=0;i<22;i++){const p=(a*.33+i*.137)%1,al=clamp(a*1.5)*sin(PI*p);save(()=>{g.globalAlpha=al*.7;heart(70+(i*197)%950+sin(t*1.5+i)*26,1880-p*1800,26+(i*13)%34,i%3?T:'#8FE3DC',sin(t+i)*.3)})}
  if(u>0){save(()=>{g.translate(330,880);g.scale(3.5,3.5);g.translate(-110,-110);player(u,D,-190)})
    save(()=>{g.translate(750,880);g.scale(-3.5,3.5);g.translate(-110,-110);player(u,T,-190,-1)})}
  if(a>0){const k=back(a/.4)*(1+.07*max(0,sin(t*2*PI))**3);heart(540,600,190*k,'#fff');heart(540,597,160*k,T);save(()=>{g.translate(540,592);g.scale(k,k);text('7',0,34,130,'#fff')})}
  head(['CONTROL TV'],t,27.9,INK,1400,250);save(()=>{g.globalAlpha=at(t,28.4,.5);text('Hecho con amor para ti',540,1510,72,D,{f:'R',w:600})
    });if(t>29){save(()=>{g.globalAlpha=at(t,29,.4);rr(410,1590,260,76,38);g.fillStyle=T;g.fill();text('Edición 7',540,1642,42,'#06302F',{f:'R',w:700})})}
  const e=at(t,30.5,.5);if(e){g.fillStyle=`rgba(255,255,255,${e})`;g.fillRect(0,0,W,H)}}}}
let S=[]
function draw(t){g.setTransform(1,0,0,1,0,0);g.globalAlpha=1;let i=S.length-1;while(S[i].en>t)i--;const p=(t-S[i].en)/.35
  const una=k=>save(()=>{const e=S[k];titular=e.titular;e.d(t-e.en+e.s);titular=null;if(e.n)save(()=>{g.beginPath();g.arc(104,396,62,0,7);g.fillStyle='#fff';g.fill();g.beginPath();g.arc(104,396,54,0,7);g.fillStyle=T;g.fill();text(e.n,104,428,92,'#06302F')})})
  if(i&&p<1){una(i-1);const r=out(p)*1150;g.beginPath();g.arc(540,960,r+34,0,7);g.fillStyle=T;g.fill();save(()=>{g.beginPath();g.arc(540,960,r,0,7);g.clip();una(i)})}else una(i)}
const q=new URLSearchParams(location.search)
window.ready=(async()=>{const J=await(await fetch('videos.json')).json(),v=J.videos[q.get('v')||'anuncio'];let en=0,n=0
  S=v.lista.map(k=>{const e={...E[k],en,titular:v.titulares?.[k],n:v.numeros&&!['titulo','irtitulo','irnada','final'].includes(k)?++n:0};en+=J.escenas[k].dur;return e})
  await Promise.all([...['control','espera','hablando','apps','tactil','teclado','lista','codigo','ayuda','gestos',...['irlista','irmarcas','irprueba','irauto','irresp','irlisto','ircontrol','irayuda','irbotones','irok','permiso','nolista','revisa','causa','busca'],...[1,2,3,4,5,6,7].map(i=>'guia'+i)].map(load),document.fonts.load('900 50px S'),document.fonts.load('600 50px R')]);draw(+q.get('t')||0);return true})()
