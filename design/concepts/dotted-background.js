const {chromium}=require('playwright');const fs=require('fs');
(async()=>{const b=await chromium.launch();const p=await b.newPage({viewport:{width:1206,height:677}});
const ref='data:image/jpeg;base64,'+fs.readFileSync(process.argv[2]).toString('base64');
await p.setContent('<body style="margin:0"><canvas width=1206 height=677></canvas></body>');
for(const mode of ['light','dark']){
await p.evaluate(mode=>{const c=document.querySelector('canvas'),g=c.getContext('2d'),W=1206,H=677,d=mode==='dark';
g.fillStyle=d?'#1a1d38':'#e6eefd';g.fillRect(0,0,W,H);
const glow=(x,y,rx,ry,col)=>{g.save();g.translate(x,y);g.scale(rx,ry);const r=g.createRadialGradient(0,0,0,0,0,1);r.addColorStop(0,col);r.addColorStop(1,col.slice(0,7)+'00');g.fillStyle=r;g.fillRect(-1,-1,2,2);g.restore()};
glow(580,-30,640,300,d?'#3d4f9cff':'#b0c6f8ff');
glow(-30,260,430,330,d?'#4e3478ff':'#eed6fcff');
glow(1230,700,420,330,d?'#2c3a78ff':'#d4dafcff');
glow(0,700,380,300,d?'#2e2a62ff':'#ded9fcff');
glow(1230,0,330,260,d?'#27305eff':'#dde3fcff');
const S=19.2;
const cluster=(cx,cy,rx,ry,col,a)=>{for(let x=S/2-S;x<W+S;x+=S)for(let y=S*.9;y<H+S;y+=S){const k=1-Math.hypot((x-cx)/rx,(y-cy)/ry);if(k<=0)continue;const r=Math.min(1,k*1.15)*6;if(r<.7)continue;g.globalAlpha=a*Math.min(1,.2+k);g.fillStyle=col;g.beginPath();g.arc(x,y,r,0,7);g.fill()}g.globalAlpha=1};
cluster(115,115,360,310,d?'#8f9cf0':'#9aa9ee',d?.42:.5);
cluster(1030,140,370,300,'#ffffff',d?.17:.55);
cluster(150,520,330,310,'#ffffff',d?.14:.52);
cluster(1100,545,370,300,d?'#7f9bf0':'#b9ccf6',d?.36:.55);
},mode);
await p.screenshot({path:`${process.argv[3]}/dots-${mode}.png`});}
await p.setContent(`<body style="margin:0;background:#111;font:22px sans-serif;color:#fff;width:1206px"><div style="padding:8px">Yours</div><img src="${ref}" width=1206><div style="padding:8px">Drawn in code, light</div><img src="data:image/png;base64,${fs.readFileSync(process.argv[3]+'/dots-light.png').toString('base64')}"><div style="padding:8px">Possible dark version</div><img src="data:image/png;base64,${fs.readFileSync(process.argv[3]+'/dots-dark.png').toString('base64')}"></body>`);
await p.screenshot({path:process.argv[3]+'/dots-compare.png',fullPage:true});await b.close()})();
