'use strict';
let generation=0, vision;
el('people').onclick=()=>el('personPanel').hidden=!el('personPanel').hidden;
el('forget').onclick=()=>{
  generation++;group=null;peopleNames.clear();el('groups').replaceChildren();el('analysis').textContent='';
  el('identify').disabled=false;render();
};
function loadVision(){
  if(!vision)vision=new Promise((resolve,reject)=>{
    const s=node('script');s.src='modules/vision.js';s.onerror=reject;
    s.onload=async()=>{
      try{
        await faceapi.tf.setBackend('cpu');await faceapi.tf.ready();
        await Promise.all([faceapi.nets.tinyFaceDetector,faceapi.nets.faceLandmark68TinyNet,faceapi.nets.faceRecognitionNet].map(net=>net.loadFromUri('./modules')));
        resolve();
      }catch(e){reject(e)}
    };
    document.head.append(s);
  }).catch(e=>{vision=null;throw e});
  return vision;
}
function portrait(canvas,box){
  const out=node('canvas');out.width=out.height=90;
  const side=Math.max(box.width,box.height)*1.25;
  out.getContext('2d').drawImage(canvas,box.x+(box.width-side)/2,box.y+(box.height-side)/2,side,side,0,0,90,90);
  return out;
}
el('identify').onclick=async()=>{
  const batch=files.filter(f=>kind(f)===1).slice(0,150);
  if(!batch.length){el('analysis').textContent='Adicione fotos primeiro.';return}
  el('forget').click();
  const id=generation,clusters=[],status=el('analysis');
  el('identify').disabled=true;status.textContent='Preparando análise no aparelho…';
  let skipped=0;
  try{
    await loadVision();
    for(const [index,f] of batch.entries()){
      if(id!==generation)return;
      status.textContent='Foto '+(index+1)+' de '+batch.length;
      let bitmap;
      try{
        bitmap=await createImageBitmap(f);
        if(id!==generation)return;
        const c=node('canvas'),ratio=Math.min(1,960/Math.max(bitmap.width,bitmap.height));
        c.width=Math.max(1,bitmap.width*ratio);c.height=Math.max(1,bitmap.height*ratio);
        c.getContext('2d').drawImage(bitmap,0,0,c.width,c.height);
        const hits=await faceapi.detectAllFaces(c,new faceapi.TinyFaceDetectorOptions({inputSize:416,scoreThreshold:.55})).withFaceLandmarks(true).withFaceDescriptors();
        if(id!==generation)return;
        for(const hit of hits){
          let match,best=.48;
          for(const candidate of clusters){
            if(candidate.photos.has(f))continue;
            const d=faceapi.euclideanDistance(hit.descriptor,candidate.descriptor);
            if(d<best){best=d;match=candidate}
          }
          if(!match){
            match={descriptor:hit.descriptor,photos:new Set(),image:portrait(c,hit.detection.box)};
            clusters.push(match);
          }
          match.photos.add(f);
        }
      }catch{skipped++}finally{bitmap?.close()}
    }
    if(id!==generation)return;
    clusters.sort((a,b)=>b.photos.size-a.photos.size);
    const named=new Map();
    for(const [i,{image,photos}] of clusters.entries()){
      const card=node('article'),name=node('input');name.placeholder='Pessoa '+(i+1);name.autocomplete='off';
      name.setAttribute('aria-label','Nome da pessoa '+(i+1));
      name.oninput=()=>{
        named.set(photos,name.value.trim());
        peopleNames.clear();
        for(const [set,label] of named)if(label)for(const photo of set){
          if(!peopleNames.has(photo))peopleNames.set(photo,[]);
          peopleNames.get(photo).push(label);
        }
        render();
      };
      card.append(image,name,button('Ver fotos ('+photos.size+')',()=>{
        group=photos;tab=0;el('search').value=el('month').value='';render();el('count').scrollIntoView();
      }));
      el('groups').append(card);
    }
    status.textContent=clusters.length+' grupos sugeridos · '+skipped+' fotos não processadas';
  }catch{if(id===generation)status.textContent='Modelo indisponível. Verifique a conexão e tente novamente.'}
  finally{if(id===generation)el('identify').disabled=false}
};

// DGH1: magic, credential ID length, credential ID, PRF input, IV, authenticated ciphertext.
const random=n=>crypto.getRandomValues(new Uint8Array(n));
async function platformVault(file,open,id){
  if(!window.PublicKeyCredential||!await PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable())throw Error();
  if(file.size>limit+(open?1100:0))throw Error();
  const data=new Uint8Array(await file.arrayBuffer()),magic=new TextEncoder().encode('DGH1');
  let credential,salt,iv,header;
  if(open){
    const n=new DataView(data.buffer).getUint16(4);
    if(magic.some((b,i)=>data[i]!==b)||!n||n>1024||data.length<66+n)throw Error();
    credential=data.slice(6,6+n);salt=data.slice(6+n,38+n);iv=data.slice(38+n,50+n);header=data.slice(0,50+n);
  }else{
    if(id!==session)throw Error();
    const created=await navigator.credentials.create({publicKey:{
      challenge:random(32),rp:{name:'DiskGram'},user:{id:random(32),name:'DiskGram',displayName:'Cofre DiskGram'},
      pubKeyCredParams:[-7,-257].map(alg=>({type:'public-key',alg})),
      authenticatorSelection:{authenticatorAttachment:'platform',userVerification:'required',residentKey:'discouraged'},
      extensions:{prf:{}},timeout:60000
    }});
    if(!created?.getClientExtensionResults().prf?.enabled)throw Error();
    credential=new Uint8Array(created.rawId);salt=random(32);iv=random(12);
    if(!credential.length||credential.length>1024)throw Error();
    header=new Uint8Array(50+credential.length);header.set(magic);new DataView(header.buffer).setUint16(4,credential.length);
    header.set(credential,6);header.set(salt,6+credential.length);header.set(iv,38+credential.length);
  }
  if(id!==session)throw Error();
  const assertion=await navigator.credentials.get({publicKey:{
    challenge:random(32),allowCredentials:[{type:'public-key',id:credential,transports:['internal']}],
    userVerification:'required',extensions:{prf:{eval:{first:salt}}},timeout:60000
  }});
  const secret=assertion?.getClientExtensionResults().prf?.results?.first;
  if(!secret||id!==session)throw Error();
  const key=await crypto.subtle.importKey('raw',secret,'AES-GCM',false,['encrypt','decrypt']);
  const params={name:'AES-GCM',iv,additionalData:header};
  return open?new Blob([await crypto.subtle.decrypt(params,key,data.subarray(header.length))]):
    new Blob([header,await crypto.subtle.encrypt(params,key,data)]);
}
el('hello').onchange=async e=>{
  const f=e.target.files[0],id=session;
  if(!f)return;
  e.target.value='';el('hello').disabled=true;
  const open=/\.dgh$/i.test(f.name);
  say('Confirme no autenticador do aparelho.');
  try{
    const result=await platformVault(f,open,id);
    if(id===session){download(result,open?f.name.slice(0,-4):f.name+'.dgh');say('Confira o download antes de fechar.')}
  }catch{if(id===session)say('Operação cancelada, arquivo inválido ou autenticador sem suporte a PRF. O original foi mantido.')}
  finally{el('hello').disabled=false}
};
