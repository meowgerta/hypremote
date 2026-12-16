package dev.touchlink.pad

import java.net.*
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.*

class Link(qr: String) {
    private val fields = qr.split('|')
    val host = fields.getOrNull(1).orEmpty()
    private class Item(val command:String?, var x:Int=0, var y:Int=0)
    private val pending = LinkedBlockingQueue<Item>(256)
    private var tail:Item?=null
    private val socket = Socket()
    companion object {
        fun validAddress(ip:String) = ip.split('.').let { parts ->
            parts.size==4 && parts.all { it.toIntOrNull() in 0..255 && it.toInt().toString()==it }
        }
        fun readHost(code:String):String? {
            val f=code.split('|')
            if(f.size!=4 || f[0]!="MR2" || !validAddress(f[1]))return null
            return f[1].takeIf { f[2].matches(Regex("[0-9a-f]{64}")) && f[3].matches(Regex("[0-9a-f]{32}")) }
        }
    }
    init { require(readHost(qr)!=null) }
    fun close() {
        socket.close()
        synchronized(this){tail=null;pending.clear();pending.offer(Item("P"))}
    }
    @Synchronized fun send(cmd: String):Boolean {
        if(socket.isClosed)return false
        tail=null
        return pending.offer(Item(cmd))
    }
    // Merge only adjacent, unsent motion. Never cross a button/key boundary.
    @Synchronized fun move(dx:Int,dy:Int){
        if(socket.isClosed)return
        val prev=tail
        if(prev!=null && prev.x+dx in -1000..1000 && prev.y+dy in -1000..1000){
            prev.x+=dx
            prev.y+=dy
        }else{
            val next=Item(null,dx,dy)
            if(pending.offer(next))tail=next
        }
    }
    @Synchronized private fun takeCommand(item:Item):String {
        if(item===tail)tail=null
        return item.command ?: "M ${item.x} ${item.y}"
    }

    @Volatile var canHold=false
    @Volatile var controls:String?=null
    var received:(String)->Unit={}
    fun run(sent: (String) -> Unit = {}, ready: (String) -> Unit) {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(c: Array<X509Certificate>, t: String) = error("client")
            override fun checkServerTrusted(c: Array<X509Certificate>, t: String) {
                val hash = MessageDigest.getInstance("SHA-256").digest(c.first().encoded)
                val pin = fields[2].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                if (!MessageDigest.isEqual(hash, pin)) throw java.security.cert.CertificateException("pin")
            }
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trust), null)
        socket.connect(InetSocketAddress(host,48484),4000)
        socket.tcpNoDelay = true
        socket.soTimeout = 5000
        (ctx.socketFactory.createSocket(socket,host,48484,true) as SSLSocket).use { tls ->
            val offer=controls!=null
            if(offer) tls.sslParameters=tls.sslParameters.apply{applicationProtocols=arrayOf("hypremote-sync2","hypremote-sync1")}
            tls.startHandshake()
            canHold=offer && tls.applicationProtocol=="hypremote-sync2"
            val sync=canHold || (offer && tls.applicationProtocol=="hypremote-sync1")
            val out = tls.outputStream.bufferedWriter()
            val input = tls.inputStream.bufferedReader()
            fun write(s: String) { out.write(s); out.write("\n"); out.flush() }
            write(fields[3])
            // The longest reply is a five-field settings snapshot.
            fun reply():String {
                val line=StringBuilder()
                while(line.length<256){
                    val c=input.read()
                    if(c==10)return line.toString()
                    check(c in 32..126){"Invalid reply"}
                    line.append(c.toChar())
                }
                error("Reply too long")
            }
            val response = reply()
            val token = if (response=="OK") fields[3] else {
                check(response.matches(Regex("OK [a-f0-9]{32}")))
                response.substring(3)
            }
            var last=""
            fun exchange(){
                val local=controls ?: return
                write("S "+local)
                val response=reply()
                check(response.startsWith("S "))
                last=local
                val remote=response.substring(2)
                if(remote!=local)received(remote)
            }
            if(sync)exchange()
            ready(fields.take(3).joinToString("|")+"|"+token)
            // Regular commands already keep the connection alive. Probe only when idle.
            while (!socket.isClosed) {
                val cmd = pending.poll(if(sync) 1000 else 5000,TimeUnit.MILLISECONDS)?.let{takeCommand(it)}
                if (cmd!=null && cmd!="P") {
                    write(cmd)
                    if(cmd.startsWith("T ")) {
                        check(reply()=="T")
                        sent(cmd.substring(2))
                    }
                }
                if(sync && !socket.isClosed && (cmd==null || controls!=last))exchange()
                else if (cmd==null && !socket.isClosed) {
                    write("P")
                    check(reply()=="P")
                }
            }
        }
    }
}
