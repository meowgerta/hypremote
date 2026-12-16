package dev.touchlink.pad

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.exp

class PointerMotion(private val density: Float, private val emit: (Int, Int) -> Unit) {
    private var lastX=0f
    private var lastY=0f
    private var time=0L
    private var speed=0f
    private var accelerate=false
    private var sx=0.0
    private var sy=0.0
    private var scale=0f
    var moved=false
        private set

    fun begin(x:Float,y:Float,percent:Int,accelerated:Boolean=false,ms:Long=0) {
        lastX=x;lastY=y;time=ms;speed=0f
        accelerate=accelerated
        sx=0.0;sy=0.0;moved=false
        scale=1.8f/density*(percent/100f)
    }

    fun sample(x:Float,y:Float,ms:Long=0) {
        var dx=x-lastX
        var dy=y-lastY
        val distance=hypot(dx,dy)
        if (!moved) {
            val slop=1.5f*density
            if (distance<=slop)return
            dx*=1f-slop/distance;dy*=1f-slop/distance
            moved=true
        }
        var gain=1f
        if(accelerate){
            val dt=(ms-time).coerceAtLeast(1L).toFloat()
            val instant=distance/density/dt
            speed+=(instant-speed)*(1f-exp(-dt/16f))
            val v=((speed-.22f)/1.20f).coerceIn(0f,1f)
            gain+=1.35f*v*v*(3f-2f*v)
        }
        lastX=x;lastY=y;time=ms
        sx+=dx*scale*gain
        sy+=dy*scale*gain
        val ix=sx.roundToInt()
        val iy=sy.roundToInt()
        if(ix!=0 || iy!=0){emit(ix,iy);sx-=ix;sy-=iy}
    }
}
