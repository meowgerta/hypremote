import dev.touchlink.pad.Link
fun main(args:Array<String>) {
    motionChecks()
    updateChecks()
    shapeChecks()
    check(runCatching{ Link("invalid") }.exceptionOrNull() is IllegalArgumentException)
    val qr=args[0]
    val closed=Link(qr)
    closed.close()
    check(!closed.send("L"))
    check(Link.readHost(qr)=="127.0.0.1")
    check(Link.readHost(qr.dropLast(1))==null)
    for (ip in listOf("127.0.0.256","127.1.1","1.2..4","01.02.03.04","1.2.3.4|"))check(!Link.validAddress(ip))
    check(Link.validAddress("192.168.1.45"))
    fun attempt(credentials:String, valid:Boolean):String {
        val link=Link(credentials)
        val initial="123:2,1:2,1:1,450:1,15:3"
        var synced=false
        if(valid){
            link.controls=if(credentials==qr)initial else "100:1,0:1,1:1,450:1,12:1"
            link.received={check(it==initial);synced=true;link.controls=it}
        }
        var saved=""
        var confirmed=false
        try {
            link.run(sent={ check(it=="Привет");confirmed=true;link.close() }) {
                check(link.canHold);saved=it
                if(!valid) { link.close();return@run }
                if(credentials==qr) kotlin.concurrent.thread(isDaemon=true){
                    repeat(550){link.move(1,-1);Thread.sleep(10)}
                    link.send("R+");link.send("T Привет")
                } else {
                link.send("L+");link.send("L-");link.send("R+");link.send("R-");link.send("S -4");link.move(30,-15);link.send("L");link.move(-30,15);link.send("R")
                repeat(4){link.move(1,0)}; link.move(0,-2)
                for(k in listOf("0 enter","4 c","5 z","8 tab","64 left")+(1..12).map{"0 f$it"}) link.send("K $k")
                link.send("T Привет")
                }
            }
        } catch(e:Exception) {
            if(valid) throw e
        } finally { link.close() }
        check(saved.isNotEmpty()==valid && confirmed==valid)
        if(valid && credentials!=qr)check(synced)
        return saved
    }
    for (i in listOf(2,3)) {
        val fields=qr.split("|").toMutableList()
        fields[i]="0".repeat(fields[i].length)
        attempt(fields.joinToString("|"),false)
    }
    val saved=attempt(qr,true)
    check(saved!=qr)
    attempt(qr,false)
    check(attempt(saved,true)==saved)
    println("Pairing, QR replay rejection, reconnect and text confirmation OK")
}
