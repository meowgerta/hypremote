package dev.touchlink.pad

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import kotlin.math.*

// Keep the platform press/focus states. The extra grain also works with the
// software renderer, which draws the platform ripple as a flat colour.
class GrainRipple(fill:Int,private val corners:FloatArray,private val density:Float) :
    RippleDrawable(ColorStateList.valueOf(if(Color.luminance(fill)>.45f)0x28000000 else 0x28FFFFFF),
        GradientDrawable().apply{setColor(fill);cornerRadii=corners},
        GradientDrawable().apply{setColor(Color.WHITE);cornerRadii=corners}){
    private val light=Color.luminance(fill)>.45f
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        color=if(light)Color.BLACK else Color.WHITE
        strokeCap=Paint.Cap.ROUND
        strokeWidth=max(1f,density*1.14f)
    }
    private var hx=Float.NaN
    private var hy=Float.NaN
    private var startX=0f
    private var startY=0f
    private var down=false
    private var time=1f
    private var tween:ValueAnimator?=null
    private val clip=Path()
    private var samples=FloatArray(0)
    private var active=FloatArray(0)
    init {
        if(android.os.Build.VERSION.SDK_INT>=31)
            setEffectColor(ColorStateList.valueOf(if(light)0x55000000 else 0x66ffffff))
    }
    override fun setHotspot(x:Float,y:Float){
        hx=x;hy=y
        super.setHotspot(x,y)
    }
    override fun onStateChange(stateSet:IntArray):Boolean{
        val changed=super.onStateChange(stateSet)
        val press=android.R.attr.state_pressed in stateSet && android.R.attr.state_enabled in stateSet
        if(press && !down && !bounds.isEmpty && ValueAnimator.areAnimatorsEnabled()){
            startX=if(hx.isNaN())bounds.exactCenterX() else hx
            startY=if(hy.isNaN())bounds.exactCenterY() else hy
            val n=(bounds.width()*bounds.height()/(density*density*6f)).toInt().coerceIn(80,4800)
            if(samples.size!=n*2){
                samples=FloatArray(n*2)
                active=FloatArray(samples.size)
                val random=java.util.Random(9821L)
                for(i in samples.indices)samples[i]=random.nextFloat()
            }
            clip.rewind()
            clip.addRoundRect(RectF(bounds),corners,Path.Direction.CW)
            tween?.cancel()
            tween=ValueAnimator.ofFloat(0f,1f).apply{
                duration=245
                interpolator=android.view.animation.LinearInterpolator()
                addUpdateListener{time=it.animatedFraction;invalidateSelf()}
                start()
            }
        }
        down=press
        return changed
    }
    override fun draw(canvas:Canvas){
        super.draw(canvas)
        if(time>=1f || samples.isEmpty())return
        val w=bounds.width().toFloat()
        val h=bounds.height().toFloat()
        val far=hypot(max(startX-bounds.left,bounds.right-startX),max(startY-bounds.top,bounds.bottom-startY))
        val r=far*(1f-(1-time)*(1-time))
        val lo=max(0f,r*.54f-10*density)
        var used=0
        for(i in samples.indices step 2){
            val x=bounds.left+samples[i]*w
            val y=bounds.top+samples[i+1]*h
            val d=(x-startX)*(x-startX)+(y-startY)*(y-startY)
            if(d in lo*lo..r*r && (i+(time*23).toInt())%5!=0){
                active[used++]=x;active[used++]=y
            }
        }
        paint.alpha=((1-time)*if(light)82 else 118).toInt()
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawPoints(active,0,used,paint)
        canvas.restore()
    }
}
