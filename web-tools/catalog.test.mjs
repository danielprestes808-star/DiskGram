import {content,manifest,restore,folderFor} from './catalog.mjs'
import {drivePanel} from './drive.mjs'
import assert from 'node:assert/strict'
import {readFileSync,mkdtempSync,rmSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {execFileSync} from 'node:child_process'
const dir=mkdtempSync(join(tmpdir(),'diskgram-interop-'))
try{
 execFileSync(process.env.JAVA_HOME?join(process.env.JAVA_HOME,'bin','java'):'java',['-cp',process.argv[2],'-Dfile.encoding=UTF-8','web-tools/CatalogFixture.java',dir])
 const read=f=>readFileSync(join(dir,f))
 const key=await restore(read('key'),'test-ação')
 const m=await manifest('tde1:'+read('manifest').toString('base64'),key)
 assert.equal(m.n,'teste.jpg')
 assert.equal(folderFor({...m,fid:'private'},new Map([['private',{hd:true}]])),null)
 const file=read('file')
 async function* chunks(){for(let i=0;i<file.length;i+=1001)yield file.subarray(i,i+1001)}
 const pieces=[]
 for await(const block of content(chunks(),key,true))pieces.push(block)
 const plain=Buffer.concat(pieces)
 assert.equal(plain.length,m.s)
 assert.ok(plain.every((v,i)=>v===(i&255)))
 // A test double checks the UI without a real Telegram account.
 const dom=new Map()
 class Element{
  constructor(){this.value='';this.children=[]}
  add(child){this.children.push(child)}
  append(child){this.add(child)}
  replaceChildren(...children){this.children=children}
 }
 globalThis.document={
  createElement:()=>new Element(),
  getElementById:id=>{if(!dom.has(id))dom.set(id,new Element());return dom.get(id)}
 }
 globalThis.Option=class{constructor(label,value){this.label=label;this.value=value}}
 const get=document.getElementById
 const media={fileSize:file.length}
 const item={id:10,media,text:'tde1:'+read('manifest').toString('base64')}
 let saved
 globalThis.window={showSaveFilePicker:async()=>({createWritable:async()=>{
   const buffers=[]
   return {write:b=>buffers.push(b),close:()=>{saved=Buffer.concat(buffers)}}
 }})}
 const lock=drivePanel({
  async *iterDialogs(){yield {peer:{type:'chat',displayName:'Test',inputPeer:123}}},
  async getHistory(chat,{offset}){
   assert.equal(chat,123)
   if(offset)return [{id:1,text:'#diskgram-keybackup',media:{fileSize:read('key').length}}]
   return Object.assign([item],{next:{id:9}})
  },
  async downloadAsBuffer(){return read('key')},
  async getMessages(){return [item]},
  downloadAsIterable:chunks
 })
 await get('showDrives').onclick()
 get('drives').value='1'
 get('passphrase').value='test-ação'
 await get('openDrive').onclick()
 assert.equal(get('passphrase').value,'')
 assert.equal(get('results').children.length,1)
 await get('results').children[0].onclick()
 assert.deepEqual(saved,plain)
 lock()
 assert.equal(get('results').children.length,0)
 console.log('PASS Telegram mock · pagination, recovery, catalog, save and lock')
 console.log('PASS Kotlin -> Web · key backup, encrypted caption, multi-frame file and hidden folder')
}finally{rmSync(dir,{recursive:true,force:true})}
