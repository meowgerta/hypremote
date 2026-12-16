package dev.touchlink.pad

/** Platform-independent checks shared with the loopback test suite. */
object UpdatePolicy {
    private val source=Regex("[a-zA-Z0-9][a-zA-Z0-9-]{0,38}/[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,99}")
    private val component=Regex("0|[1-9][0-9]{0,5}")
    fun valid(repo:String)=source.matches(repo)
    fun version(s:String):Long?=s.removePrefix("v").split('.').takeIf{
        it.size==3 && it.all(component::matches)
    }?.fold(0L){n,v->n*1000000+v.toLong()}

    fun <T> sameSigner(current:Set<T>,candidate:Set<T>)=current.isNotEmpty() && current==candidate

    fun validAsset(size:Long,digest:String)=size in 1L..(64L*1024*1024) &&
        digest.matches(Regex("sha256:[a-f0-9]{64}"))
}
