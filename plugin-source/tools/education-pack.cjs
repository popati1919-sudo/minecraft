// Original frost palette and UV maps. Run in a temporary resource pack directory.
const fs=require('node:fs'),z=require('node:zlib'),assert=require('node:assert/strict');
const write=(path,data)=>{fs.mkdirSync(require('node:path').dirname(path),{recursive:true});fs.writeFileSync(path,data)};
const u=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n>>>0);return b};
function chunk(type,bytes){
 const body=Buffer.concat([Buffer.from(type),bytes]);
 let c=-1;
 for(const b of body){c^=b;for(let k=0;k<8;k++)c=(c>>>1)^((c&1)?0xedb88320:0)}
 return Buffer.concat([u(bytes.length),body,u(~c)]);
}
function png(path,w,h,draw){
 const stride=1+4*w,raw=Buffer.alloc(h*stride);
 const pixel=(x,y,hex)=>{if(x>=0&&x<w&&y>=0&&y<h)raw.writeUInt32BE(hex*256+255,y*stride+1+4*x)};
 draw(pixel);
 const data=z.deflateSync(raw);assert.deepEqual(z.inflateSync(data),raw);
 write(path+'.png',Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([u(w),u(h),Buffer.from([8,6,0,0,0])])),chunk('IDAT',data),chunk('IEND',Buffer.alloc(0))]));
}
const manifest={format_version:2,header:{name:'Larry SMP • Givre',description:'Education — remplace aussi les améthystes, zombies et boules de neige ordinaires.',uuid:'a0b43081-1e7a-49dd-8107-a7aa857105fd',version:[1,0,0],min_engine_version:[1,20,0]},modules:[{type:'resources',uuid:'c6b4021c-05c1-463e-9f29-6acb173f9da1',version:[1,0,0]}]};
write('manifest.json',JSON.stringify(manifest,null,2));
const ice=[0x345289,0x527fc1,0x76aae2,0x98d6ff,0xc8ecff,0xf6ffff];
function cluster(height){return pixel=>{
 for(const [base,len,lean] of [[1,5,-1],[14,4,1],[4,10,-2],[12,9,2],[9,12,1],[7,15,-1]]){
 const h=Math.ceil(len*height/15);
 for(let i=0;i<h;i++){
 const x=base+Math.round(lean*i/h),r=Math.min(2,h-1-i);
 for(let j=-r;j<=r;j++)pixel(x+j,15-i,ice[i>=h-2?5:j<0?4:j===0?3:i<3?0:1]);
 }}
 for(let x=0;x<16;x++) pixel(x,15,ice[1+x%3]);
}}
for(const [name,h] of Object.entries({amethyst_cluster:15,large_amethyst_bud:12,medium_amethyst_bud:9,small_amethyst_bud:6})) png('textures/blocks/'+name,16,16,cluster(h));
png('textures/items/amethyst_shard',16,16,cluster(15));
png('textures/items/snowball',16,16,p=>{
 for(let y=0;y<16;y++)for(let x=0;x<16;x++){
 const d=(x-7.5)**2+(y-7.5)**2;
 if(d<48)p(x,y,ice[d>34?0:x+y>18?1:x+y>13?2:x+y>10?4:5]);
 }});
png('textures/entity/zombie/zombie',64,64,p=>{
 const skin=[0x2f666d,0x346f76,0x38757a,0x438087],frost=[0xbbe1e6,0xd4f2f1,0xf2ffff];
 for(let y=0;y<32;y++)for(let x=0;x<64;x++){
   if(y<16&&x>=32)continue;
   const k=(x*17+y*13+x*y*7)%43;
   const cold=y<16?y<=8+k%3||y===15&&k%3===0:y<=19+k%4||y>=30-k%2;
   p(x,y,cold?frost[k%3]:skin[k%4]);
 }
 for(const x of [9,10,13,14])p(x,11,0x0d2840);
 p(9,11,0x97f5ff);p(14,11,0x97f5ff);
 for(let x=10;x<14;x++)p(x,14,0x163b4d);
});
