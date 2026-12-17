package com.drdisagree.diskgram.desktop

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sun.net.httpserver.*
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import java.io.*
import java.net.*
import java.util.UUID
import java.util.concurrent.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

internal class ExplorerConnect(directory: File, lan: Boolean, receive: Boolean, receiveRoot: File = File(System.getProperty("user.home"),"Downloads/DiskGram"), val allowed: suspend () -> Boolean) : AutoCloseable {
    private val root = directory.canonicalFile.also { require(directory.isAbsolute && it.isDirectory && it.parentFile != null) }
    private val files = root.listFiles()?.filter { it.isFile && !it.isHidden && safeSegment(it.name) &&
        !it.name.startsWith(".") && !java.nio.file.Files.isSymbolicLink(it.toPath()) && it.canonicalFile.parentFile == root }?.sortedBy { it.name } ?: error("Pasta inacessível")
    private val ip = if (!lan) "127.0.0.1" else NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress ?: error("Sem IPv4 de rede local")
    private val secret = UUID.randomUUID().toString()
    internal val cert = HeldCertificate.Builder().commonName("DiskGram").addSubjectAlternativeName(ip).build()
    private val tls = HandshakeCertificates.Builder().heldCertificate(cert).build()
    val fingerprint = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(cert.certificate.encoded))
    private val server = HttpsServer.create(InetSocketAddress(ip,0),8)
    private val pool = Executors.newFixedThreadPool(6)
    val url = "https://$ip:${server.address.port}/$secret/"
    private val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(30)
    val expired get() = System.nanoTime() >= deadline
    val status = MutableStateFlow("${files.size} arquivos disponíveis")
    private val positions = ConcurrentHashMap<Int, Long>()
    private val quota = java.util.concurrent.atomic.AtomicLong(2L shl 30)
    val inbox = File(receiveRoot,"${UUID.randomUUID()}")
    private fun valid() = !expired && runBlocking { allowed() }
    init {
        server.httpsConfigurator = HttpsConfigurator(tls.sslContext())
        server.executor = pool
        server.createContext("/") { x ->
            try {
                val path = x.requestURI.path
                require(path.startsWith("/$secret/") && valid())
                val route = path.removePrefix("/$secret/")
                val h = x.responseHeaders
                h.set("Cache-Control","no-store")
                h.set("Referrer-Policy","no-referrer")
                h.set("X-Content-Type-Options","nosniff")
                h.set("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; media-src 'self'; img-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'")
                fun reply(value:String, type:String = "text/plain") {
                    val bytes = value.toByteArray()
                    h.set("Content-Type","$type; charset=utf-8")
                    x.sendResponseHeaders(200,bytes.size.toLong())
                    x.responseBody.write(bytes)
                }
                val post = x.requestMethod == "POST"
                require(!post || x.requestHeaders.getFirst("X-DiskGram") == "1")
                when {
                    route.isEmpty() && !post -> reply(page(receive),"text/html")
                    route == "send" && post && receive -> {
                        val length = x.requestHeaders.getFirst("Content-Length").toLong()
                        require(length in 1..(1L shl 30) && quota.addAndGet(-length) >= 0)
                        check(inbox.mkdirs() || inbox.isDirectory)
                        check(inbox.usableSpace > length + 536870912L)
                        val name = URLDecoder.decode(x.requestHeaders.getFirst("X-Name"),"UTF-8")
                        require(safeSegment(name) && name.length <= 160)
                        val temp = File.createTempFile("dg-", ".part", inbox)
                        try {
                            temp.outputStream().use { copy(x.requestBody,it,length,"Recebendo $name") }
                            val dest = File(inbox, UUID.randomUUID().toString().take(8)+"-"+name+".download")
                            java.nio.file.Files.move(temp.toPath(),dest.toPath())
                            reply("Recebido")
                        } finally { temp.delete() }
                    }
                    route.startsWith("time/") -> {
                        val id = route.substringAfter('/').toInt()
                        require(id in files.indices)
                        if (post) positions[id] = x.requestURI.query.toLong().coerceIn(0,31536000)
                        reply((positions[id] ?: 0L).toString())
                    }
                    route.startsWith("file/") && !post -> {
                        val f = files[route.substringAfter('/').toInt()]
                        require(!java.nio.file.Files.isSymbolicLink(f.toPath()) && f.canonicalFile.parentFile == root && !f.isHidden && f.isFile)
                        val mime = when (f.extension.lowercase()) {
                            "mp4","webm" -> "video/"+f.extension.lowercase()
                            "jpg","jpeg" -> "image/jpeg"
                            "png","webp","gif" -> "image/"+f.extension.lowercase()
                            "mp3" -> "audio/mpeg"
                            else -> "application/octet-stream"
                        }
                        h.set("Content-Type",mime)
                        if (mime.startsWith("application") || x.requestURI.query == "download")
                            h.set("Content-Disposition","attachment; filename*=UTF-8''"+URLEncoder.encode(f.name,"UTF-8").replace("+","%20"))
                        val range = x.requestHeaders.getFirst("Range")
                        val first = range?.substringAfter("bytes=")?.substringBefore('-')?.toLong() ?: 0
                        val last = minOf(f.length()-1,range?.substringAfter('-')?.toLongOrNull() ?: Long.MAX_VALUE)
                        require(first >= 0 && first <= last+1)
                        h.set("Accept-Ranges","bytes")
                        if (range != null) h.set("Content-Range","bytes $first-$last/${f.length()}")
                        val size = last-first+1
                        h.set("Content-Length",size.toString())
                        x.sendResponseHeaders(if (range==null) 200 else 206,if(x.requestMethod=="HEAD") -1 else size)
                        if(x.requestMethod!="HEAD") f.inputStream().use { it.channel.position(first); copy(it,x.responseBody,size,f.name) }
                    }
                    else -> x.sendResponseHeaders(404,-1)
                }
            } catch (_: Exception) { runCatching { x.sendResponseHeaders(403,-1) } }
            finally { x.close() }
        }
        server.start()
    }
    private fun copy(input:InputStream,out:OutputStream,size:Long,name:String) {
        val buf = ByteArray(262144)
        var done = 0L
        var nextCheck = 0L
        while(done<size) {
            if (done >= nextCheck || expired) { check(valid()); nextCheck = done + 4194304L }
            val n = input.read(buf,0,minOf(buf.size.toLong(),size-done).toInt())
            check(n>0)
            out.write(buf,0,n)
            done += n
            status.value = "$name · $done / $size bytes"
        }
    }
    override fun close() { server.stop(0); pool.shutdownNow() }
    private fun page(receive:Boolean) = """
<!doctype html><html lang=pt-BR><meta name=viewport content="width=device-width,initial-scale=1"><meta charset=utf-8><title>DiskGram Web</title>
<style>body{background:#101522;color:#e9f0ff;font:17px system-ui;margin:5vw auto;max-width:850px;padding:16px}a,button,input{color:#8de5d0;background:none;border:none;font:inherit;padding:12px;overflow-wrap:anywhere}button{cursor:pointer;text-align:left}section{display:flex;align-items:center;justify-content:space-between;border-bottom:1px solid #323949}video,img{width:100%;max-height:55vh;object-fit:contain}input{max-width:90%;background:#202939;border-radius:10px}button:focus,a:focus{outline:3px solid #8de5d0}body{max-width:980px;margin:3vw auto}header,nav,.tools{display:flex;gap:10px;align-items:center;flex-wrap:wrap}header{justify-content:space-between}h1{font-size:25px}h1 span{color:#7ff1d6}nav button,select,.tools button{border-radius:22px;background:#202d43;color:#d5e6ff;padding:10px 15px}nav button[aria-pressed=true]{background:#89baff;color:#092044}section{background:#162135;padding:6px;border-radius:14px;margin:6px 0;gap:6px}section button{flex:1;color:#fafcff;min-width:0}small,output{color:#adbed5;font-size:14px}section[hidden]{display:none}#player:empty{display:none}#player{background:#090d14;border-radius:20px;padding:12px;margin:12px 0}audio{width:100%}button:hover,a:hover{color:white;background:#2e4a68;border-radius:16px}#search{flex:1;min-width:145px}#msg{display:block;padding:8px}#drop{border:1px dashed #6382a4;padding:12px;border-radius:16px}#drop.over{background:#244669}@media(max-width:530px){section{flex-wrap:wrap}section small{display:none}nav{gap:4px}nav button{font-size:14px;padding:9px}}</style>
<header><h1>DiskGram <span>Web</span></h1><small>Sessão temporária · <span id=clock></span></small></header>
<div id=player></div>
<nav aria-label="Categorias"><button aria-pressed=true>Tudo</button><button>Fotos</button><button>Vídeos</button><button>Música</button><button>Outros</button></nav>
<p class=tools><input id=search aria-label="Pesquisar nesta pasta" placeholder="Pesquisar nesta pasta"><select id=order aria-label="Ordenar"><option value=name>Nome</option><option value=size>Maiores</option><option value=date>Recentes</option></select></p>
<div class=tools><output id=summary></output><button id=previews>Carregar prévias visíveis</button><button id=cast hidden>Transmitir vídeo</button></div>
${if(receive) "<p id=drop>Arraste arquivos ou envie ao PC <input type=file id=pick multiple><output id=msg></output></p>" else ""}
${files.mapIndexed { i,f ->
    val name = f.name.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
    "<section data-size='${f.length()}' data-date='${f.lastModified()}'><button data-id='$i'>$name</button><small></small><a href='file/$i?download'>Baixar</a></section>"
}.joinToString("")}
<script>
const byId=id=>document.getElementById(id),search=byId('search'),order=byId('order'),player=byId('player');
const rows=[...document.querySelectorAll('section')],tabs=[...document.querySelectorAll('nav button')];
const bytes=n=>n<1024?n+' B':n<1048576?(n/1024).toFixed(1)+' KB':n<1073741824?(n/1048576).toFixed(1)+' MB':(n/1073741824).toFixed(2)+' GB';
let category=0;
for(const row of rows){
 const name=row.querySelector('button').textContent;
 row.fileName=name;row.kind=/\.(png|webp|jpe?g|gif)$/i.test(name)?1:/\.(mp4|webm)$/i.test(name)?2:/\.mp3$/i.test(name)?3:4;
 row.querySelector('small').textContent=bytes(+row.dataset.size);
}
function refresh(){
 const query=search.value.trim().toLocaleLowerCase();let total=0,count=0;
 for(const r of rows){
 r.hidden=!!((category&&category!==r.kind)||!r.fileName.toLocaleLowerCase().includes(query));
 if(!r.hidden){total+=+r.dataset.size;count++}
 }
 byId('summary').textContent=count?count+(count===1?' arquivo · ':' arquivos · ')+bytes(total):'Nenhum arquivo encontrado';
}
tabs.forEach((tab,i)=>tab.onclick=()=>{category=i;tabs.forEach(t=>t.setAttribute('aria-pressed',String(t===tab)));refresh()});
order.onchange=()=>{rows.sort((a,b)=>order.value==='name'?a.fileName.localeCompare(b.fileName,'pt-BR',{numeric:true}):b.dataset[order.value]-a.dataset[order.value]);rows.forEach(r=>document.body.appendChild(r))};
order.onchange();search.oninput=refresh;refresh();
const end=Date.now()+${TimeUnit.NANOSECONDS.toMillis((deadline-System.nanoTime()).coerceAtLeast(0L))};
function tick(){const t=Math.max(0,Math.ceil((end-Date.now())/1000));byId('clock').textContent=t?Math.floor(t/60)+':'+String(t%60).padStart(2,'0'):'encerrada'}
tick();setInterval(tick,1000);
const post=(url,body,headers={})=>fetch(url,{method:'POST',headers:{'X-DiskGram':'1',...headers},body});
const cast=document.getElementById('cast'), previews=document.getElementById('previews');
previews.onclick=()=>{
 const watcher=new IntersectionObserver(entries=>entries.forEach(({target,isIntersecting})=>{
 if(!isIntersecting)return;watcher.unobserve(target);
 const image=/\.(png|webp|jpe?g|gif)$/i.test(target.textContent);
 if(!image&&!/\.(mp4|webm)$/i.test(target.textContent))return;
 const thumb=document.createElement(image?'img':'video');thumb.style='width:90px;height:64px;object-fit:cover';thumb.preload='metadata';thumb.muted=true;
 thumb.src='file/'+target.dataset.id+(image?'':'#t=0.2');target.parentNode.prepend(thumb);
 }));
 document.querySelectorAll('button[data-id]').forEach(b=>watcher.observe(b));previews.hidden=true;
};
document.querySelectorAll('button[data-id]').forEach(b=>b.onclick=async()=>{
 const i=b.dataset.id,isImage=/\.(png|webp|jpe?g|gif)$/i.test(b.textContent);
 if(!isImage&&!/\.(mp4|webm|mp3)$/i.test(b.textContent))return b.nextElementSibling.click();
 const v=document.createElement(isImage?'img':b.parentNode.kind===3?'audio':'video');
 const title=document.createElement('p');title.textContent=b.textContent;
 const move=step=>{
 const siblings=rows.filter(r=>!r.hidden&&r.kind===b.parentNode.kind),at=siblings.indexOf(b.parentNode);
 if(at<0||!siblings[at+step])return;
 v.pause?.();siblings[at+step].querySelector('button').click();
 };
 const prev=document.createElement('button'),next=document.createElement('button');
 prev.textContent='Anterior';prev.onclick=()=>move(-1);next.textContent='Próximo';next.onclick=()=>move(1);
 const close=document.createElement('button');close.textContent='Fechar';close.onclick=()=>{v.pause?.();player.replaceChildren();cast.hidden=true};
 player.replaceChildren(title,v,prev,next,close);v.controls=true;
 if(!isImage){const t=Number(await(await fetch('time/'+i)).text());v.onloadedmetadata=()=>v.currentTime=t;
 let last=t;v.ontimeupdate=()=>{if(Math.abs(last-v.currentTime)>5){last=v.currentTime;post('time/'+i+'?'+Math.floor(last))}};
 v.onpause=()=>post('time/'+i+'?'+Math.floor(v.currentTime));v.onended=()=>{post('time/'+i+'?0');if(v.tagName==='AUDIO')move(1)}}
 v.src='file/'+i;v.scrollIntoView();v.focus();if(v.tagName==='AUDIO')v.play().catch(()=>{});
 cast.hidden=isImage||!v.remote;cast.onclick=()=>v.remote.prompt().catch(()=>cast.textContent='Escolha um dispositivo compatível')
});
if(byId('pick')){
 const pick=byId('pick'),drop=byId('drop'),msg=byId('msg');
 async function send(files){
 if(pick.disabled||!files.length)return;
 pick.disabled=true;let sent=0,failed=0;
 for(const f of files){
 msg.textContent='Enviando '+(sent+failed+1)+' de '+files.length+' · '+f.name;
 try{if(f.size>0&&f.size<=1073741824&&(await post('send',f,{'X-Name':encodeURIComponent(f.name)})).ok)sent++;else failed++}catch{failed++}
 }
 msg.textContent=sent+' recebidos · '+failed+' falhas';pick.disabled=false;pick.value='';
 }
 pick.onchange=()=>send([...pick.files]);
 drop.ondragover=e=>{e.preventDefault();drop.classList.add('over')};
 drop.ondragleave=()=>drop.classList.remove('over');
 drop.ondrop=e=>{e.preventDefault();drop.classList.remove('over');send([...e.dataTransfer.files])};
}
</script></html>"""
}

@Composable
internal fun ConnectPanel(drive: WindowsExplorerDrive,state: MountState) {
    val session by drive.connectSession.collectAsState()
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf("") }
    var lan by remember { mutableStateOf(false) }
    var receive by remember { mutableStateOf(false) }
    val active = session
    if (active == null) {
        Text("DiskGram Web · Compartilhe apenas os arquivos diretamente nesta pasta por 30 minutos. Qualquer pessoa com o link poderá baixá-los. Use uma rede privada.")
        DirectoryField("Pasta a compartilhar",path,true) { path=it }
        RowCheck("Permitir outros aparelhos na rede local",lan) { lan=it }
        RowCheck("Receber em Downloads/DiskGram com extensão .download",receive) { receive=it }
        Button({scope.launch { drive.share(File(path),lan,receive) }}, enabled=state.mounted && !state.paused && path.isNotBlank()) { Text("Iniciar sessão") }
    } else {
        val status by active.status.collectAsState()
        Text(status)
        if (!active.url.startsWith("https://127.0.0.1:")) {
            Text("DiskGram Drop · Leia no celular conectado à mesma rede privada. O código dá acesso aos arquivos da sessão.")
            com.drdisagree.diskgram.presentation.components.QrCode(active.url, "Abrir sessão temporária de transferência", androidx.compose.ui.Modifier.size(192.dp))
        }
        OutlinedTextField(active.url,{},readOnly=true,label={Text("Link privado")})
        Text("Certificado temporário. Confira o SHA-256 antes de confiar no navegador. Se não conseguir conferir, encerre.")
        Text(active.fingerprint)
        TextButton({java.awt.Desktop.getDesktop().browse(URI(active.url))}) {Text("Abrir no navegador")}
        Button(drive::stopSharing) { Text("Encerrar sessão") }
    }
}

@Composable private fun RowCheck(label:String,value:Boolean,change:(Boolean)->Unit) {
    androidx.compose.foundation.layout.Row { Checkbox(value,change); Text(label) }
}
