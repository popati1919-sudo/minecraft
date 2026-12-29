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
const manifest={format_version:2,header:{name:'Larry SMP • Givre',description:'Education — remplace aussi les stalactites, améthystes, zombies et boules de neige ordinaires.',uuid:'a0b43081-1e7a-49dd-8107-a7aa857105fd',version:[1,2,0],min_engine_version:[1,20,0]},modules:[{type:'resources',uuid:'c6b4021c-05c1-463e-9f29-6acb173f9da1',version:[1,2,0]}]};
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
// Glacons suspendus. Les largeurs se raccordent aux limites de chaque bloc.
const facets=[0x344e85,0x506cac,0x6689cb,0x86aaf0,0xa6cafe,0xc4e5ff,0xeaf9ff,0xffffff];
for(const [part,top,bottom] of [['base',23,14],['middle',14,14],['frustum',14,9],['tip',9,1],['merge',9,5]]){
 for(const direction of ['down','up']){
 png('textures/blocks/pointed_dripstone_'+direction+'_'+part,32,32,put=>{
  const p=(x,y,color)=>put(x,direction==='down'?y:31-y,color);
  for(let y=0;y<32;y++){
   let t=y/31, w=Math.round(top*(1-t)+bottom*t);
   if(part==='base') w+=Math.round(4*(1-t)**6);
   const left=16-Math.ceil(w/2);
   for(let i=0;i<w;i++){
    const f=i/w, k=(i*17+Math.floor(y/3)*31)%11;
    let col=f<.14?3:f<.32?5:f<.53?3:f<.78?2:4;
    if(k<2)col--;
    if((y+Math.floor(i*.72))%19<3) col+=2;
    if(i===0||i===w-1)col=4+(y%5===0?2:0);
    if(part==='tip'&&y>20)col+=Math.floor((y-18)/4);
    if(part==='base'&&y<3)col-=2;
    p(left+i,y,facets[Math.min(7,Math.max(0,col))]);
   }
  }
  if(part==='base')for(const [x,len] of [[1,7],[5,14],[26,10],[30,5]]){
   for(let y=0;y<len;y++)for(let dx=-1;dx<=1;dx++)
    if(y<len-3||dx===0)p(x+dx,y,facets[y>=len-3?6:dx<0?4:2]);
  }
 });
 }
}
// Un disque avec contour transparent en main et un sprite orienté vers la caméra en vol.
const orb=p=>{
 for(let y=0;y<32;y++)for(let x=0;x<32;x++){
   const dx=x-15.5,dy=y-15.5,r=dx*dx+dy*dy;
   if(r>202)continue;
   let col=dx+dy<-10?5:dx+dy<0?4:dx+dy<10?3:2;
   if(r>128) col=dx+dy<0?6:4;
   if(r>164) col=dx+dy<-6?2:0;
   if(r<128&&((x+2*y)%23<3||((x-y+40)%21===0)))col++;
   if((x-10)**2+(y-9)**2<9||x===8&&y===14||x===21&&y===22)col=7;
   p(x,y,facets[col]);
 }
};
png('textures/items/snowball',32,32,orb);
// Keep the native projectile renderer. Both hands and flight use the item atlas.
write('textures/item_texture.json',JSON.stringify({resource_pack_name:'larry_givre',texture_name:'atlas.items',texture_data:{snowball:{textures:'textures/items/snowball'}}}));
const terrain={};
for(const part of ['base','middle','frustum','tip','merge']){
 terrain['pointed_dripstone_'+part]={textures:['down','up'].map(d=>'textures/blocks/pointed_dripstone_'+d+'_'+part)};
}
write('textures/terrain_texture.json',JSON.stringify({resource_pack_name:'larry_givre',texture_name:'atlas.terrain',texture_data:terrain}));
// Native zombie UV layout. Keep the optional hat transparent.
png('textures/entity/zombie/zombie',64,32,p=>{
 const skin=[0x325659,0x395f60,0x3f6969,0x487373],frost=[0x9ec6d0,0xc1dce0,0xe1f2f1];
 for(let y=0;y<32;y++)for(let x=0;x<64;x++){
   if(y<16&&x>=32)continue;
   const k=(x*17+y*13+x*y*7)%43;
   const cold=y<16 ? y<8 || y===8&&k%5===0 || y>=14+k%2
      : y<20+k%3 || y>=29+k%3;
   p(x,y,cold?frost[k%3]:skin[k%4]);
 }
 for(const x of [9,10,13,14])p(x,11,0x102433);
 p(8,11,0x8fc5cf);p(15,11,0x8fc5cf);
 for(let x=10;x<14;x++)p(x,13,0x223f44);
});
