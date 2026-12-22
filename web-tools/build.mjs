import {build} from 'esbuild'
import {copyFileSync as copy,mkdirSync,writeFileSync,readFileSync,readdirSync} from 'node:fs'
const out='../website/modules/'
mkdirSync(out,{recursive:true})
await build({entryPoints:['telegram.js'],bundle:true,format:'esm',minify:true,outfile:out+'account.js',legalComments:'eof'})
for(const f of ['mtcute.wasm','mtcute-simd.wasm'])copy('node_modules/@mtcute/wasm/'+f,out+f)
const face='node_modules/@vladmandic/face-api/'
copy(face+'dist/face-api.js',out+'vision.js')
for(const f of readdirSync(face+'model'))if(/^(tiny_face_detector|face_landmark_68_tiny|face_recognition)_model/.test(f))copy(face+'model/'+f,out+f)
let notices=''
for(const name of Object.keys(JSON.parse(readFileSync('package-lock.json')).packages)){
 if(!name||!name.startsWith('node_modules/'))continue
 for(const suffix of ['/LICENSE','/LICENSE.md','/LICENSE.txt'])try{
   notices+=name+'\n'+readFileSync(name+suffix,'utf8')+'\n';break
 }catch{}
}
writeFileSync(out+'licenses.txt',notices)
