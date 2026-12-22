import {restore,manifest,folders,folderFor,content} from './catalog.mjs'
export function drivePanel(client){
 const el=id=>document.getElementById(id),say=s=>el('progress').textContent=s
 let session=0,rows=[],key,peer,options=[],urls=new Set()
 function reset(){
  session++;rows=[];key=peer=null;el('results').replaceChildren()
  el('passphrase').value=el('query').value='';el('searchDrive').hidden=true
  el('openDrive').disabled=false;say('')
 }
 el('drives').onchange=reset
 el('lockDrive').onclick=reset
 el('showDrives').onclick=async()=>{
  reset();const id=session;options=['me'];el('drives').replaceChildren(new Option('Mensagens Salvas','0'))
  el('showDrives').disabled=true;say('Buscando conversas…')
  try{
   for await(const dialog of client.iterDialogs({archived:'keep'})){
    if(session!==id)return
    const chat=dialog.peer
    if(chat.type!=='chat')continue
    el('drives').add(new Option(chat.displayName,String(options.push(chat.inputPeer)-1)))
   }
   if(session===id)say('Escolha a unidade usada pelo DiskGram.')
  }catch{if(session===id)say('A lista de conversas ficou incompleta. Tente novamente.')}
  finally{el('showDrives').disabled=false}
 }
 async function save(row){
  const id=session,m=row.data,selected=peer,secret=key
  const name=m.n.replace(/[\\/\x00-\x1f:*?"<>|]/g,'_')
  let writer
  try{
   if(window.showSaveFilePicker)writer=await (await window.showSaveFilePicker({suggestedName:name})).createWritable()
   else if(m.s>64*1024*1024){say('Para arquivos acima de 64 MiB use um navegador com salvamento direto ou o aplicativo.');return}
   const chunks=[]
   let size=0
   for(let i=0;i<row.parts.size;i++){
    if(session!==id)throw Error()
    const [msg]=await client.getMessages(selected,row.parts.get(i))
    const part=await manifest(msg.text,secret)
    if(part.id!==m.id||(part.pi??0)!==i||part.s!==m.s||part.mt!==m.mt||!!part.e!==!!m.e||part.tr!=null||part.hd)throw Error()
    for await(const b of content(client.downloadAsIterable(msg.media),secret,m.e)){
     size+=b.length
     if(size>m.s||session!==id)throw Error()
     if(writer)await writer.write(b);else chunks.push(b)
    }
   }
   if(size!==m.s||session!==id)throw Error()
   if(writer)await writer.close()
   else{
    const a=document.createElement('a');a.href=URL.createObjectURL(new Blob(chunks));a.download=name
    urls.add(a.href);a.click();setTimeout(()=>{URL.revokeObjectURL(a.href);urls.delete(a.href)},30000)
   }
   if(session===id)say('Arquivo salvo · '+name)
  }catch(e){await writer?.abort().catch(()=>{});if(id===session)say(e.name==='AbortError'?'Salvamento cancelado.':'Arquivo incompleto ou alterado. Atualize a unidade.')}
 }
 function render(){
  const q=el('query').value.toLocaleLowerCase(),results=el('results')
  const matches=rows.filter(row=>row.title.toLocaleLowerCase().includes(q))
  results.replaceChildren();el('total').textContent=matches.length+' arquivos'
  let index=0
  function more(){
   for(const row of matches.slice(index,index+60)){
    const b=document.createElement('button');b.textContent=row.title
    b.disabled=row.parts.size!==Math.max(row.data.pc||1,1)||!row.parts.has(0)||!!(row.data.e&&!key)
    if(b.disabled)b.textContent+=' · incompleto ou bloqueado'
    b.onclick=async()=>{b.disabled=true;try{await save(row)}finally{b.disabled=false}}
    results.append(b)
   }
   index+=60
   if(index<matches.length){const b=document.createElement('button');b.textContent='Mostrar mais';b.onclick=()=>{b.remove();more()};results.append(b)}
  }
  more()
 }
 el('query').oninput=render
 el('openDrive').onclick=async()=>{
  let phrase=el('passphrase').value
  reset()
  const id=session,selected=options[Number(el('drives').value)]
  if(!selected)return say('Busque as unidades primeiro.')
  el('openDrive').disabled=true
  let offset,count=0,failed=0,backup,treeData,secret
  const entries=[],byId=new Map()
  try{
   do{
    const page=await client.getHistory(selected,{offset,limit:100})
    if(session!==id)return
    for(const msg of page){
     if(!msg.media||typeof msg.text!=='string')continue
     if(!backup&&msg.text.startsWith('#diskgram-keybackup')&&msg.media.fileSize<=4096)backup=msg.media
     if(!treeData&&msg.text.startsWith('#diskgram-folders')&&msg.media.fileSize<=16777216)treeData=msg.media
     if(/^tde?1:/.test(msg.text))entries.push([msg.id,msg.text])
    }
    count+=page.length;say(count+' mensagens consultadas · '+entries.length+' registros encontrados')
    if(offset&&page.next&&page.next.id>=offset.id)throw Error()
    offset=page.next
   }while(offset)
   if(phrase){
    if(!backup)return say('Nenhum backup de chave nesta unidade. Confira a conversa escolhida.')
    try{secret=await restore(await client.downloadAsBuffer(backup),phrase)}
    catch{if(session===id)say('Não foi possível restaurar a chave. Confira a senha e a unidade.');return}
    finally{phrase=''}
   }
   if(session!==id)return
   let tree=new Map()
   if(treeData){
    const bytes=await client.downloadAsBuffer(treeData)
    if(session!==id)return
    try{tree=await folders(bytes,secret)}catch{return say('Não foi possível abrir as pastas. Confira a senha de recuperação.')}
   }
   for(const [message,text] of entries){
    if(session!==id)return
    try{
     if(!secret&&text.startsWith('tde1:')){failed++;continue}
     const m=await manifest(text,secret)
     let row=byId.get(m.id)
     if(!row){row={data:m,parts:new Map()};byId.set(m.id,row)}
     if(m.mt>row.data.mt)row.data=m
     if((m.pi??0)===0&&row.first==null)row.first=m
     if(!row.parts.has(m.pi??0))row.parts.set(m.pi??0,message)
    }catch{failed++}
   }
   if(session!==id)return
   for(const row of byId.values()){
    const m=row.data=row.first??row.data,path=folderFor(m,tree)
    if(m.tr!=null||m.hd||path===null)continue
    row.title=[m.fv?'★':'',path,m.n,m.ar?'· Arquivado':''].filter(Boolean).join(' ')
    rows.push(row)
   }
   peer=selected;key=secret
   el('searchDrive').hidden=false;render()
   say(count+' mensagens consultadas · '+failed+' registros bloqueados ou ilegíveis')
  }catch{if(session===id){rows=[];say('Leitura interrompida. Tente novamente.')}}finally{if(session===id)el('openDrive').disabled=false}
 }
 el('drive').hidden=false
 return ()=>{reset();options=[];el('drives').replaceChildren();el('drive').hidden=true;urls.forEach(url=>URL.revokeObjectURL(url))}
}
