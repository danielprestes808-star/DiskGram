'use strict';
const el = id => document.getElementById(id);
const node = (name,text) => {
  const item=document.createElement(name);
  if(text!==undefined)item.textContent=text;
  return item;
};
function button(text,click){
  const b=node('button',text);
  b.onclick=click;
  return b;
}
let installPrompt;
window.addEventListener('beforeinstallprompt',event=>{
  event.preventDefault();installPrompt=event;el('install').hidden=false;
});
el('install').onclick=async()=>{
  if(!installPrompt)return;
  const prompt=installPrompt;installPrompt=null;el('install').hidden=true;
  await prompt.prompt();
};
if(location.protocol!=='file:' && 'serviceWorker' in navigator){
  navigator.serviceWorker.register('./web-worker.js').then(()=>navigator.serviceWorker.ready).then(()=>{
    el('offline').textContent=' · Interface disponível offline';
  }).catch(()=>{el('offline').textContent=' · Modo offline indisponível'});
}
const peopleNames=new Map();
const files=[], urls=new Map(), duplicates=new Set();
const categories=['Tudo','Fotos','Cinema','Música','Outros','Duplicados'];
let tab=0, session=0, group=null;
const say = text => el('msg').textContent=text;
const size = n => n<1024?n+' B':n<1048576?(n/1024).toFixed(1)+' KiB':(n/1048576).toFixed(1)+' MiB';
function kind(f){
  if(/^image\/(jpeg|png|gif|webp|avif)$/.test(f.type))return 1;
  if(f.type.startsWith('video/'))return 2;
  if(f.type.startsWith('audio/'))return 3;
  return 4;
}
function url(f){
  if(!urls.has(f))urls.set(f,URL.createObjectURL(f));
  return urls.get(f);
}
function download(blob,name){
  const a=node('a');
  a.href=URL.createObjectURL(blob);a.download=name;a.click();
  setTimeout(()=>URL.revokeObjectURL(a.href),30000);
}
let disposeTimeline;
function timeline(media){
  const row=node('div'),slider=node('input'),preview=node('video'),time=node('output');
  row.className='timeline';slider.type='range';slider.min=0;slider.value=0;slider.step=0.1;
  slider.setAttribute('aria-label','Prévia e posição do vídeo');
  preview.muted=true;preview.playsInline=true;preview.hidden=true;preview.preload='metadata';
  let timer,drag=false;
  const stamp=t=>Math.floor(t/60)+':'+String(Math.floor(t%60)).padStart(2,'0');
  const stop=()=>{clearTimeout(timer);drag=false;preview.hidden=true};
  slider.oninput=()=>{
    drag=true;time.textContent=stamp(+slider.value);clearTimeout(timer);
    timer=setTimeout(()=>{
      if(!preview.src)preview.src=media.src;
      preview.currentTime=+slider.value;
    },80);
  };
  preview.onseeked=()=>{preview.hidden=!drag};
  slider.onchange=()=>{stop();media.currentTime=+slider.value};
  slider.onpointercancel=slider.onblur=stop;
  media.ondurationchange=()=>{slider.max=media.duration;slider.disabled=!Number.isFinite(media.duration)};
  slider.disabled=true;
  media.ontimeupdate=()=>{if(!drag){slider.value=media.currentTime;time.textContent=stamp(media.currentTime)}};
  row.append(preview,slider,time);el('controls').append(row);
  disposeTimeline=()=>{stop();preview.removeAttribute('src');preview.load()};
}
function closeView(){
  disposeTimeline?.();disposeTimeline=null;
  el('screen').querySelectorAll('video,audio').forEach(m=>{m.pause();m.onended=m.onerror=null;m.removeAttribute('src');m.load()});
  el('screen').replaceChildren();el('controls').replaceChildren();
  el('title').textContent='';el('viewer').hidden=true;
}
function month(f){
  const d=new Date(f.lastModified);
  return d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0');
}
function visible(){
  const q=el('search').value.toLocaleLowerCase();
  const matches=files.filter(f=>(!group||group.has(f))&&(!el("month").value||month(f)===el("month").value)&&(!tab||(tab===5?duplicates.has(f):kind(f)===tab))&&(f.name.toLocaleLowerCase().includes(q)||peopleNames.get(f)?.some(name=>name.toLocaleLowerCase().includes(q))));
  switch(el('sort').value){
    case 'size': return matches.sort((a,b)=>b.size-a.size);
    case 'date': return matches.sort((a,b)=>b.lastModified-a.lastModified);
    case 'name': return matches.sort((a,b)=>a.name.localeCompare(b.name,'pt-BR',{numeric:true}));
    default:return matches;
  }
}
function show(f,play=false){
  closeView();
  const k=kind(f), media=node(['','img','video','audio','p'][k]);
  el('viewer').hidden=false;el('title').textContent=f.name;
  const move=n=>{
    const queue=visible().filter(x=>kind(x)===k),i=queue.indexOf(f);
    if(i>=0&&queue[i+n])show(queue[i+n],true);
  };
  if(k===4)media.textContent='Prévia indisponível para este formato.';
  else media.src=url(f);
  if(k===2||k===3){
    if(k===2)timeline(media);
    media.controls=true;media.playsInline=true;
    const speed=node('select');speed.setAttribute('aria-label','Velocidade da reprodução');
    for(const rate of [0.5,0.75,1,1.25,1.5,1.75,2,2.5,3]){
      const opt=node('option',rate+'×');opt.value=rate;opt.selected=rate===1;speed.append(opt);
    }
    speed.onchange=()=>media.playbackRate=Number(speed.value);
    el('controls').append(speed,button('Voltar 10 s',()=>media.currentTime=Math.max(0,media.currentTime-10)),
      button('Avançar 10 s',()=>{if(Number.isFinite(media.duration))media.currentTime=Math.min(media.duration,media.currentTime+10)}));
    media.onended=()=>move(1);
    media.onerror=()=>say('O navegador não conseguiu reproduzir este formato.');
    if(play)media.play().catch(()=>say('Toque em reproduzir para continuar.'));
  }
  el('screen').append(media);
  el('controls').append(button('Anterior',()=>move(-1)),button('Próximo',()=>move(1)),
    button('Salvar cópia',()=>download(f,f.name)));
  if(k===1)el('controls').append(button('Digitalizar',()=>scan(f)));
  el('viewer').scrollIntoView({block:'nearest'});
}
function render(){
  document.querySelectorAll('nav button').forEach((b,i)=>b.setAttribute('aria-pressed',String(i===tab)));
  const rows=visible();
  el('count').textContent=rows.length?rows.length+(rows.length===1?' arquivo · ':' arquivos · ')+size(rows.reduce((n,f)=>n+f.size,0)):'Nenhum arquivo nesta seleção';
  el('list').replaceChildren();
  if(group)el('list').append(button('Mostrar todas as pessoas',()=>{group=null;render()}));
  let index=0;
  function more(){
    for(const f of rows.slice(index,index+60)){
      const card=button(f.name,()=>show(f));
      card.append(node('small',categories[kind(f)]+' · '+size(f.size)));
      if(kind(f)===1){
        const img=node('img');img.alt='';img.loading='lazy';img.src=url(f);card.prepend(img);
      }
      el('list').append(card);
    }
    index+=60;
    if(index<rows.length){
      const next=button('Mostrar mais',()=>{next.remove();more()});
      el('list').append(next);
    }
  }
  more();
}
function add(items){
  group=null;
  for(const f of items)files.push(f);
  const albums=el('month');
  albums.length=1;albums.value='';
  for(const key of [...new Set(files.map(month))].sort().reverse()){
    albums.add(new Option(key.slice(5)+' / '+key.slice(0,4),key));
  }
  albums.hidden=albums.length<2;
  duplicates.clear();tab=0;el('search').value='';render();
}
categories.forEach((name,i)=>document.querySelector('nav').append(button(name,()=>{tab=i;render()})));
el('search').oninput=render;
el('month').onchange=render;
el('sort').onchange=render;
el('close').onclick=closeView;
el('pick').onchange=e=>{add([...e.target.files]);e.target.value='';say('')};
el('clear').onclick=()=>{
  session++;el('forget').click();el('personPanel').hidden=true;closeView();urls.forEach(u=>URL.revokeObjectURL(u));urls.clear();
  el('pass').value='';el('secure').hidden=true;files.length=0;add([]);say('Sessão limpa. Os arquivos originais permanecem no aparelho.');
};
const limit=64*1024*1024;
el('check').onclick=async()=>{
  const id=session, groups=new Map(),counts=new Map(),batch=files.slice();
  for(const f of batch)counts.set(f.size,(counts.get(f.size)||0)+1);
  duplicates.clear();let skipped=0;
  for(const f of batch){
    if(counts.get(f.size)<2)continue;
    if(f.size>limit){skipped++;continue}
    try{
      const hash=new Uint8Array(await crypto.subtle.digest('SHA-256',await f.arrayBuffer())).join('.');
      if(id!==session)return;
      if(groups.has(hash)){duplicates.add(groups.get(hash));duplicates.add(f)}
      else groups.set(hash,f);
    }catch{skipped++}
  }
  if(id!==session)return;
  group=null;tab=5;el('month').value=el('search').value='';render();
  say('Comparação por conteúdo até 64 MiB. '+skipped+' sem análise. Nenhum original foi apagado.');
};
async function scan(f){
  const id=session;
  try{
    const image=await createImageBitmap(f);
    if(id!==session){image.close();return}
    const c=node('canvas'),ctx=c.getContext('2d'),scale=Math.min(1,2400/Math.max(image.width,image.height));
    c.width=image.width*scale;c.height=image.height*scale;
    ctx.filter='grayscale(1) contrast(145%)';ctx.drawImage(image,0,0,c.width,c.height);image.close();
    closeView();el('viewer').hidden=false;el('title').textContent='Digitalização';el('screen').append(c);
    el('controls').append(button('Salvar imagem',()=>c.toBlob(b=>{if(b&&id===session)download(b,'documento.jpg')},'image/jpeg',0.92)),
      button('Imprimir ou salvar PDF',()=>window.print()));
    el('viewer').scrollIntoView({block:'nearest'});
  }catch{say('Escolha uma foto compatível para digitalizar.')}
}
el('scan').onchange=e=>{if(e.target.files[0])scan(e.target.files[0]);e.target.value=''};
el('vault').onclick=()=>el('secure').hidden=!el('secure').hidden;
async function vault(file,password,open){
  const encoder=new TextEncoder(), magic=encoder.encode('DGV1');
  if(password.length<12||file.size>limit+(open?48:0))throw Error();
  const data=new Uint8Array(await file.arrayBuffer());
  if(open&&(data.length<48||magic.some((b,i)=>b!==data[i])))throw Error();
  const salt=open?data.slice(4,20):crypto.getRandomValues(new Uint8Array(16));
  const iv=open?data.slice(20,32):crypto.getRandomValues(new Uint8Array(12));
  const base=await crypto.subtle.importKey('raw',encoder.encode(password),'PBKDF2',false,['deriveKey']);
  const key=await crypto.subtle.deriveKey({name:'PBKDF2',salt,iterations:600000,hash:'SHA-256'},base,
    {name:'AES-GCM',length:256},false,['encrypt','decrypt']);
  const params={name:'AES-GCM',iv,additionalData:magic};
  return open?new Blob([await crypto.subtle.decrypt(params,key,data.subarray(32))]):
    new Blob([magic,salt,iv,await crypto.subtle.encrypt(params,key,data)]);
}
el('lock').onchange=async e=>{
  const id=session,f=e.target.files[0],pass=el('pass').value;
  if(!f)return;
  e.target.value='';el('pass').value='';
  const open=/\.dgv$/i.test(f.name);
  say('Processando no aparelho…');
  try{
    const output=await vault(f,pass,open);
    if(id!==session)return;
    download(output,open?f.name.slice(0,-4):f.name+'.dgv');
    say('Confira o arquivo baixado. O nome original fica visível.');
  }catch{if(id===session)say('Confira a senha, o formato e o tamanho do arquivo.')}
};
render();
