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
<!doctype html><html lang=pt-BR><meta name=viewport content="width=device-width,initial-scale=1"><title>DiskGram Connect</title>
<style>body{background:#101522;color:#e9f0ff;font:17px system-ui;margin:5vw auto;max-width:850px;padding:16px}a,button,input{color:#8de5d0;background:none;border:none;font:inherit;padding:12px;overflow-wrap:anywhere}button{cursor:pointer;text-align:left}section{display:flex;align-items:center;justify-content:space-between;border-bottom:1px solid #323949}video,img{width:100%;max-height:55vh;object-fit:contain}input{max-width:90%;background:#202939;border-radius:10px}button:focus,a:focus{outline:3px solid #8de5d0}</style>
<h1>DiskGram · Connect</h1><div id=player></div><button id=cast hidden>Transmitir vídeo</button><button id=previews>Carregar prévias visíveis</button>
<input id=search placeholder="Pesquisar nesta pasta">
${if(receive) "<p>Enviar ao PC <input type=file id=pick><output id=msg></output></p>" else ""}
${files.mapIndexed { i,f ->
    val name = f.name.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
    "<section><button data-id='$i'>$name</button><a href='file/$i?download'>Baixar</a></section>"
}.joinToString("")}
<script>
const search=document.getElementById("search");search.oninput=()=>document.querySelectorAll('section').forEach(s=>s.style.display=s.textContent.toLowerCase().includes(search.value.toLowerCase())?'flex':'none');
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
 const v=document.createElement(isImage?'img':'video');player.replaceChildren(v);v.controls=true;
 if(!isImage){const t=Number(await(await fetch('time/'+i)).text());v.onloadedmetadata=()=>v.currentTime=t;
 let last=t;v.ontimeupdate=()=>{if(Math.abs(last-v.currentTime)>5){last=v.currentTime;post('time/'+i+'?'+Math.floor(last))}};
 v.onpause=()=>post('time/'+i+'?'+Math.floor(v.currentTime));v.onended=()=>post('time/'+i+'?0')}
 v.src='file/'+i;v.scrollIntoView();v.focus();
 cast.hidden=isImage||!v.remote;cast.onclick=()=>v.remote.prompt().catch(()=>cast.textContent='Escolha um dispositivo compatível')
});
if(document.querySelector('#pick'))pick.onchange=async()=>{const f=pick.files[0];if(!f)return;msg.textContent='Enviando…';try{msg.textContent=(await post('send',f,{'X-Name':encodeURIComponent(f.name)})).ok?'Recebido':'Envio recusado'}catch{msg.textContent='Falha na rede'}};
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
