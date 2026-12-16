import dev.touchlink.pad.PointerMotion
import kotlin.math.abs

fun motionChecks(){
    var x=0
    var y=0
    val pointer=PointerMotion(3f){dx,dy->x+=dx;y+=dy}
    pointer.begin(0f,0f,200)
    pointer.sample(2f,2f)
    check(!pointer.moved && x==0 && y==0)
    for(percent in listOf(1,25,100,200)){
        x=0;y=0
        pointer.begin(0f,0f,percent)
        pointer.sample(4.5f,0f)
        for(i in 1..1000)pointer.sample(4.5f+i*.25f,0f)
        check(abs(x-150*percent/100f)<=0.501f && y==0)
        println("1000 small samples at $percent%: x=$x")
    }
    fun diagonal(n:Int):Pair<Int,Int>{
        x=0;y=0
        pointer.begin(0f,0f,100)
        for(i in 1..n)pointer.sample(500f*i/n,-35f*i/n)
        return x to y
    }
    fun sweep(boost:Boolean,step:Long):Int{
        x=0;y=0
        pointer.begin(0f,0f,100,boost,0)
        for(i in 1..60)pointer.sample(i*10f,0f,i*step)
        return x
    }
    val normal=sweep(false,20)
    val slow=sweep(true,20)
    val rapid=sweep(true,2)
    check(normal==sweep(false,2) && slow==normal && rapid>2*normal)
    println("Acceleration off: $normal, slow: $slow, fast: $rapid")
    val fast=diagonal(1)
    check(fast==diagonal(2000) && fast.second == -21)
    println("Same diagonal endpoint for 1 and 2000 samples: $fast")
}
