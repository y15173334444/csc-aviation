// 原创像素字与螺旋桨，所有像素均在此定义 / Original lettering and rotor art, no input assets.
// 用 Node.js 22 或更高版本重建精灵图。 / Rebuild with Node.js 22 or later.
// node assets-src/creative_tab_banner/render-banner.mjs [output-directory]
import {writeFileSync, mkdirSync} from 'node:fs';
import {dirname, resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {deflateSync, crc32} from 'node:zlib';
import assert from 'node:assert/strict';
const local=dirname(fileURLToPath(import.meta.url));
const assetDir = resolve(process.argv[2] ?? resolve(local,
  '../../src/main/resources/assets/csc_aviation/textures/gui/sprites'));
mkdirSync(assetDir,{recursive:true});
const W=162, H=18, N=12;
const sheet=new Uint32Array(W*H*N);
const {PI,cos,sin,abs,min,max,floor}=Math;
const words="CSC: AVIATION";
const glyphs={
 C:['.#####.','#######','##....#','##.....','##.....','##.....','##....#','#######','.#####.'],
 S:['.#####.','#######','##....#','####...','.#####.','...####','#....##','#######','.#####.'],
 ':':['...','...','###','###','...','...','###','###','...'],
 ' ':['..','..','..','..','..','..','..','..','..'],
 A:['..###..','.#####.','###.###','##...##','##...##','#######','#######','##...##','##...##'],
 V:['##...##','##...##','##...##','##...##','##...##','##...##','.##.##.','.#####.','..###..'],
 I:['##','##','##','##','##','##','##','##','##'],
 T:['########','########','...##...','...##...','...##...','...##...','...##...','...##...','...##...'],
 O:['.#####.','#######','##...##','##...##','##...##','##...##','##...##','#######','.#####.'],
 N:['##...##','###..##','###..##','####.##','##.####','##..###','##..###','##...##','##...##'],
};
const gold=[0xfff595,0xffdb56,0xfbd14b,0xedc343,0xe9af36,0xffcf4c,0xf8b732,0xe79b2b,0xd98825];
const goldEdge=[0xfffbd5,0xfff595,0xffe875,0xffdc63,0xffcc54,0xffdf74,0xffcc51,0xffbb45,0xffb13d];
const sky=[0xdcfcff,0x99e5ff,0x83d2ff,0x73bfff,0x649ff5,0x87baff,0x6a9cff,0x588af7,0x4f74e5];
const skyEdge=[0xf5ffff,0xc4f6ff,0x9beaff,0x90dcff,0x80c4ff,0x9bd6ff,0x88c3ff,0x7eadff,0x719fff];
const slant=[2,2,2,1,1,1,0,0,0];
function title(put) {
 const strokes=[];
 let x=0;
 for(const [i,ch] of [...words].entries()) {
  const g=glyphs[ch],width=g[0].length;
  for(const [v,line] of g.entries()){
    assert.equal(line.length,width);
    for(let u=0;u<width;u++) if(line[u]==='#')
      strokes.push([x+u+slant[v],v,i<4,line[u-1]!=='#']);
  }
  x+=width+(ch===' '?1:2);
 }
 const shift=floor((W-x)/2);
 for(const [u,v,warm] of strokes) {
   if(v>=7) put(u+shift,v+5,warm?0x381d10:0x121d3b);
   put(u+shift,v+4,warm?0x824218:0x294785);
 }
 for(const [u,v,warm,edge] of strokes)
   put(u+shift,v+3,(warm?(edge?goldEdge:gold):(edge?skyEdge:sky))[v]);
}
// 气流在半径两侧分开。/ Slipstream splits to pass around the rotor.
function air(put,t){
 const palettes=[
  [0x103555,0x165480,0x1c73a1,0x329fd3,0x60dbfd,0xa6f9ff],
  [0x132750,0x193878,0x234d9b,0x3269cc,0x4f90e5,0x80caff]
 ];
 const tracks=[
 // 起点、高度、颜色、相位 / x origin, heights, palette, offset
 [0,[5,5,5,5,5,4,4,3,3,3,2,2,2,2,2,2,2,2,2,2,2,2,3,3,3,4,4,4,4,4,4],0,0],
 [0,[8,8,8,8,8,8,7,7,7,6,6,6,6,6,7,7,7,7,7,7,7,7,7,8,8,8,8,8,8],1,7],
 [0,[11,11,11,11,11,11,12,12,12,13,13,13,13,13,13,13,13,13,13,13,13,12,12,11,11,11,11,11,11,11,11,11],0,4],
 [3,[14,14,14,14,15,15,15,15,15,15,15,15,15,15,15,15,15,15,15,15,15,15,14,14,14,14],1,10],
 ];
 for(const [x0,points,col,phase] of tracks){
  points.forEach((y,i)=>{
   const x=i+x0;
   const d=(x+3*(t+phase))%36;
   const power= d<2?5:d<5?4:d<9?3:d<14?2:d<22?1:0;
   const tail=max(0,i-points.length+6);
   const value=tail>=4?0:tail>=3?0x081329:palettes[col][max(0,power-tail)];
   put(x,y,value);
  });
 }
}
function rotor(put,t){
 const cx=15.5,cy=8.5;
 const turn=2*PI/3;
 const angle=-PI*0.625+t*turn/N;
 const blades=Array.from({length:3},(_,b)=>[cos(angle+turn*b),sin(angle+turn*b)]);
 const blade=(dx,dy)=>{
  for(const [ax,ay] of blades){
   const r=dx*ax+dy*ay;
   if(r<1.5||r>8.35) continue;
   const chord= -dx*ay+dy*ax+.022*(r-2)**2;
   const w=min(1.58,0.43+r*.189,1.92-(r-7.15)*.86);
   if(abs(chord)>w) continue;
   const edge=chord/w;
   const sun=ay*.7-ax;
   if(r<3.8) return edge>0?0xaa6225:0xda9433;
   if(r>7.5) return edge*sun<0?0xfff5a1:0xd88d35;
   if(r>6.25) return edge>0?0x97501e:0xbe7420;
   if(edge*sun<-.52) return 0xfff39a;
   if(edge<-.16) return 0xffda59;
   if(edge<.44) return 0xeeb443;
   return 0xbc7029;
  }
  return 0;
 };
 const sprite=new Map(),key=(x,y)=>y*W+x;
 for(let y=0;y<H;y++) for(let x=6;x<=25;x++) {
   const dx=x-cx,dy=y-cy;
   const fill=blade(dx,dy);
   if(fill) sprite.set(key(x,y),fill);
 }
 for(let y=0;y<H;y++) for(let x=6;x<=25;x++) {
   const k=key(x,y);
   if(sprite.has(k)) put(x,y,sprite.get(k));
   else if([1,-1,W,-W].some(d=>sprite.has(k+d))) put(x,y,0x2b1a10);
 }
 const hub=[
  '.kkkk.',
  'khhhgk',
  'khisgk',
  'kgsdbk',
  'kgbbbk',
  '.kkkk.'
 ];
 const inks={k:0x412414,i:0xf3fdff,h:0xfff4a6,g:0xfab943,b:0xc37b32,s:0x92e1ff,d:0x3c679e};
 hub.forEach((line,v)=>[...line].forEach((val,u)=>{if(inks[val])put(u+13,v+6,inks[val]);}));
}
for(let f=0;f<N;f++){
 const put=(x,y,value)=>{
   assert(x>=0&&x<W&&y>=0&&y<H);
   sheet[f*W*H+y*W+x]=value;
 };
 const pair=(x,y,value)=>{put(x,y,value);put(W-x-1,y,value);};
 air(pair,f);
 rotor(pair,f);
 title(put);
}
// 无损原色导出 / Direct RGBA scanlines, no filtering or interpolation.
const uint=n=>{const buf=Buffer.alloc(4);buf.writeUInt32BE(n);return buf;};
function chunk(kind,data) {
 const raw=Buffer.concat([Buffer.from(kind),data]);
 return Buffer.concat([uint(data.length),raw,uint(crc32(raw))]);
}
const frametime=2;
const raw = Buffer.alloc(N * H * (W * 4 + 1));
for (let y = 0; y < N * H; y++) {
  for (let x = 0; x < W; x++) {
    const rgb = sheet[y * W + x];
    raw.writeUInt32BE(rgb * 256 + 255, y * (W * 4 + 1) + x * 4 + 1);
  }
}
const header = Buffer.concat([uint(W), uint(H * N), Buffer.from([8, 6, 0, 0, 0])]);
const png = Buffer.concat([
  Buffer.from('89504e470d0a1a0a', 'hex'),
  chunk('IHDR', header),
  chunk('IDAT', deflateSync(raw, {level: 9})),
  chunk('IEND', Buffer.alloc(0))
]);
writeFileSync(resolve(assetDir, 'banner.png'), png);
writeFileSync(resolve(assetDir, 'banner.png.mcmeta'),
  JSON.stringify({animation: {frametime, height: H}}, null, 2) + '\n');
