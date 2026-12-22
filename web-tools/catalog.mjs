// Reader for DiskGram's existing TDKB, tde1, TDFS and TDE1 formats.
const decoder=new TextDecoder('utf-8',{fatal:true})
const view=b=>new DataView(b.buffer,b.byteOffset,b.byteLength)
const prefix=(b,s)=>b.length>=s.length&&[...s].every((v,i)=>b[i]===v.charCodeAt(0))
function requireValid(ok){if(!ok)throw Error('Formato de backup inválido ou incompleto')}
async function open(key,b){
 requireValid(b.length>=28&&key)
 return new Uint8Array(await crypto.subtle.decrypt({name:'AES-GCM',iv:b.subarray(0,12)},key,b.subarray(12)))
}
export async function restore(b,phrase){
 requireValid(prefix(b,'TDKB')&&b.length>=27&&b[4]===1)
 const rounds=view(b).getUint32(5),hint=view(b).getUint16(25)
 requireValid(rounds>=10000&&rounds<=10000000&&hint<=512&&b.length===27+hint+60)
 const material=await crypto.subtle.importKey('raw',new TextEncoder().encode(phrase),'PBKDF2',false,['deriveKey'])
 const wrapping=await crypto.subtle.deriveKey({name:'PBKDF2',hash:'SHA-256',iterations:rounds,salt:b.slice(9,25)},material,{name:'AES-GCM',length:256},false,['decrypt'])
 const raw=await open(wrapping,b.subarray(27+hint))
 try{return await crypto.subtle.importKey('raw',raw,'AES-GCM',false,['decrypt'])}finally{raw.fill(0)}
}
export async function manifest(caption,key){
 const text=caption.startsWith('tde1:')?decoder.decode(await open(key,Uint8Array.from(atob(caption.slice(5)),c=>c.charCodeAt(0)))):caption.startsWith('td1:')?caption.slice(4):''
 const m=JSON.parse(text)
 requireValid([1,2].includes(m.v??1)&&typeof m.id==='string'&&typeof m.n==='string'&&typeof m.p==='string'&&Number.isSafeInteger(m.s)&&m.s>=0)
 return m
}
export async function folders(blob,key){
 const doc=JSON.parse(decoder.decode(prefix(blob,'TDFS')?await open(key,blob.subarray(4)):blob))
 return new Map((doc.f||[]).map(f=>[f.id,f]))
}
export function folderFor(m,tree){
 const parts=[],seen=new Set()
 let id=m.fid
 while(id){
  if(seen.has(id)||!tree.has(id))return m.p
  const f=tree.get(id)
  if(f.hd||f.tr!=null)return null
  seen.add(id);parts.push(f.n);id=f.p
 }
 return parts.length?parts.reverse().join('/'):m.p
}
export async function* content(chunks,key,encrypted){
 if(!encrypted){yield* chunks;return}
 const it=chunks[Symbol.asyncIterator]()
 let part=new Uint8Array(),pos=0
 async function take(n){
  const b=new Uint8Array(n)
  for(let i=0;i<n;){
   if(pos===part.length){const step=await it.next();requireValid(!step.done);part=step.value;pos=0}
   const count=Math.min(n-i,part.length-pos)
   b.set(part.subarray(pos,pos+count),i);i+=count;pos+=count
  }
  return b
 }
 try{
  const head=await take(13)
  requireValid(key&&prefix(head,'TDE1')&&head[4]===1)
  const iv=new Uint8Array(12),aad=new Uint8Array(9)
  iv.set(head.subarray(5));view(aad).setUint32(0,1)
  for(let i=0;;i++){
   const marker=view(await take(4)).getUint32(0),length=marker&0x7fffffff
   requireValid(length>=16&&length<=1048592&&i<4294967296)
   view(iv).setUint32(8,i);view(aad).setUint32(4,i);aad[8]=marker>>>31
   const plain=await crypto.subtle.decrypt({name:'AES-GCM',iv,additionalData:aad},key,await take(length))
   yield new Uint8Array(plain)
   if(aad[8]){requireValid(pos===part.length&&(await it.next()).done);break}
  }
 }finally{await it.return?.()}
}
