import {TelegramClient,MemoryStorage,FileLocation} from '@mtcute/web'
import QR from 'qrcode'
import {drivePanel} from './drive.mjs'
let lockDrive
const el=id=>document.getElementById(id),say=s=>el('state').textContent=s
let client,offset,authorized=false,ending=false
const abort=new AbortController()
function wipe(){
 el('second').hidden=el('qr').hidden=true
 el('qr').width=1
 el('secret').value=el('hash').value=''
}
async function finish(){
 if(ending)return
 ending=true;lockDrive?.();abort.abort();wipe();el('list').replaceChildren();el('history').hidden=true
 say('Encerrando…')
 let revoked=false
 try{if(authorized){await Promise.race([client.logOut(),new Promise((_,fail)=>setTimeout(fail,8000))]);revoked=true}}catch{}
 await client?.destroy().catch(()=>{})
 client=null
 if(revoked)location.replace('web.html')
 else say('Sessão local encerrada. Verifique as sessões em Dispositivos no Telegram. Recarregue para entrar novamente.')
}
el('exit').onclick=finish
window.addEventListener('pagehide',()=>{lockDrive?.();wipe();if(client){abort.abort();client.destroy().catch(()=>{});el('list').replaceChildren()}})
window.addEventListener('pageshow',e=>{if(e.persisted)location.reload()})
async function load(){
 el('more').disabled=true
 try{
  const page=await client.getHistory('me',{limit:40,offset})
  if(ending)return
  for(const msg of page){
   const media=msg.media
   if(!(media instanceof FileLocation)||!media.fileSize||media.fileSize>64*1024*1024)continue
   const b=document.createElement('button')
   const name=(media.fileName||('Telegram-'+msg.id+(media.type==='photo'?'.jpg':'.bin'))).replace(/[\\/\x00-\x1f]/g,'_')
   b.textContent='Baixar · '+name
   b.onclick=async()=>{
    b.disabled=true
    try{
     const bytes=await client.downloadAsBuffer(media)
     if(ending)return
     const a=document.createElement('a')
     a.href=URL.createObjectURL(new Blob([bytes]));a.download=name;a.click()
     setTimeout(()=>URL.revokeObjectURL(a.href),30000)
    }catch{if(!ending)say('Falha ao baixar o anexo.')}finally{b.disabled=false}
   }
   el('list').append(b)
  }
  offset=page.next
  el('more').hidden=!offset
  say(el('list').childElementCount+' anexos disponíveis nas mensagens consultadas.')
 }catch{if(!ending)say('Não foi possível consultar as mensagens. Tente novamente.')}
 finally{el('more').disabled=false}
}
el('more').onclick=load
el('start').disabled=false;say('')
el('start').onclick=async()=>{
 const apiId=Number(el('app').value),apiHash=el('hash').value.trim()
 if(!Number.isSafeInteger(apiId)||apiId<=0||!/^([a-f0-9]{32})$/i.test(apiHash))return say('Confira seu API ID e API hash.')
 wipe();el('login').hidden=true;el('exit').hidden=false;say('Conectando…')
 try{
  client=new TelegramClient({apiId,apiHash,storage:new MemoryStorage()})
  await client.start({abortSignal:abort.signal,qrCodeHandler:url=>{
   if(ending)return
   say('No Telegram do celular, abra Dispositivos e escaneie o QR para vincular.')
   QR.toCanvas(el('qr'),url,{width:240});el('qr').hidden=false
  },password:()=>new Promise((resolve,reject)=>{
   if(ending)return reject()
   wipe();el('second').hidden=false;say('Digite sua senha de duas etapas do Telegram.')
   el('verify').onclick=()=>{const p=el('secret').value;wipe();resolve(p)}
   abort.signal.addEventListener('abort',()=>reject(),{once:true})
  })})
  authorized=true;wipe()
  if(!ending){lockDrive=drivePanel(client);el('history').hidden=false;await load()}
 }catch{if(!ending)await finish()}
}
