package dev.touchlink.pad

import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.*
import android.os.*

class Rail(c:Context, private val colors:Palette,private val minimum:Int,private val step:Int,private val interval:Int):SeekBar(c) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private val d=resources.displayMetrics.density
    private val leftRadii=floatArrayOf(8*d,8*d,2*d,2*d,2*d,2*d,8*d,8*d)
    private val rightRadii=floatArrayOf(2*d,2*d,8*d,8*d,8*d,8*d,2*d,2*d)
    init {
        thumb=null;progressDrawable=null;background=null
        setPadding(context.dp(8),0,context.dp(8),0)
        layoutDirection=LAYOUT_DIRECTION_LTR
    }
    override fun onDraw(canvas:Canvas){
        val left=paddingLeft.toFloat()
        val right=width-paddingRight.toFloat()
        val cx=left+(right-left)*(progress-min)/(max-min).coerceAtLeast(1)
        val y=height*.5f
        fun part(a:Float,b:Float,color:Int){
            if(b<=a)return
            p.color=color
            val r=8*d
            path.rewind();path.addRoundRect(a,y-r,b,y+r,if(a==0f)leftRadii else rightRadii,Path.Direction.CW)
            canvas.drawPath(path,p)
        }
        part(0f,cx-8*d,colors.primary)
        part(cx+8*d,width.toFloat(),colors.track)
        for(value in 0..(minimum+max*step) step interval){
            if(value<minimum)continue
            val at=left+(right-left)*(value-minimum)/(max*step)
            if(kotlin.math.abs(cx-at)<10*d)continue
            p.color=if(at<cx)colors.onPrimary else colors.primary
            canvas.drawCircle(at,y,1.9f*d,p)
        }
        p.color=colors.primary
        val half=if(isPressed)15*d else 19*d
        canvas.drawRoundRect(cx-2*d,y-half,cx+2*d,y+half,2*d,2*d,p)
    }
}
class Toggle(c:Context,private val colors:Palette,checked:Boolean,animate:Boolean):View(c) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND}
    private val blend=android.animation.ArgbEvaluator()
    private var t=if(checked)1f else 0f
    init {
        if(animate && android.animation.ValueAnimator.areAnimatorsEnabled()){
            android.animation.ValueAnimator.ofFloat(1f-t,t).apply{
                duration=215
                addUpdateListener{t=it.animatedValue as Float;invalidate()}
                start()
            }
        }
    }
    override fun onDraw(canvas:Canvas){
        val d=resources.displayMetrics.density
        fun tone(a:Int,b:Int)=blend.evaluate(t,a,b) as Int
        canvas.translate(width/2f,height/2f);canvas.scale(d,d)
        p.style=Paint.Style.FILL;p.color=tone(colors.surface,colors.primary)
        canvas.drawRoundRect(-25f,-15f,25f,15f,15f,15f,p)
        p.style=Paint.Style.STROKE;p.color=tone(colors.muted,colors.primary);p.strokeWidth=2f
        canvas.drawRoundRect(-25f,-15f,25f,15f,15f,15f,p)
        canvas.translate(t*20f-10f,0f)
        canvas.scale(1+.16f*kotlin.math.sin(Math.PI.toFloat()*t),1f)
        p.style=Paint.Style.FILL;p.color=tone(colors.muted,colors.onPrimary)
        canvas.drawCircle(0f,0f,12f,p)
        p.color=tone(colors.surface,colors.primary);p.strokeWidth=1.9f
        canvas.drawLine(-4-t,4-4*t,-1.5f*t,4*t,p)
        canvas.drawLine(-1.5f*t,4*t,4+t,-4f,p)
        canvas.drawLine(-4+2.5f*t,-4+8*t,4-5.5f*t,4f,p)
    }
}

// One timer for the entire screen. A cancelled gesture must never delete text.
class RepeatKey {
    private val queue=Handler(Looper.getMainLooper())
    private var owner:View?=null
    private var repeating=false
    fun stop(){
        queue.removeCallbacksAndMessages(null)
        owner?.isPressed=false
        owner=null
    }
    fun bind(key:TextView,enabled:Boolean,delay:Int,interval:Int,fire:()->Unit){
        key.contentDescription="Backspace"
        if(!enabled)return
        key.setOnTouchListener { v,e ->
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    stop();owner=v;repeating=false;v.isPressed=true
                    v.drawableHotspotChanged(e.x,e.y)
                    queue.postDelayed({
                        if(owner===v && v.isShown && v.hasWindowFocus()){
                            repeating=true
                            v.performClick()
                        }else stop()
                    },80L)
                    queue.postDelayed(object:Runnable{
                        override fun run(){
                            if(owner!==v || !v.isShown || !v.hasWindowFocus()){stop();return}
                            fire()
                            if(owner===v)queue.postDelayed(this,interval.toLong())
                        }
                    },delay.toLong())
                }
                MotionEvent.ACTION_MOVE->if(owner===v && (e.x<0 || e.y<0 || e.x>=v.width || e.y>=v.height))stop()
                MotionEvent.ACTION_UP->if(owner===v){
                    stop()
                    if(!repeating)v.performClick()
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL->stop()
            }
            true
        }
    }
}

class MouseHold {
    private val cancel=mutableMapOf<View,()->Unit>()
    fun releaseAll(){cancel.values.toList().forEach{it()}}
    fun bind(view:TextView,key:String,link:Link,delay:Int){
        var held=false
        val begin=Runnable{
            if(view.isPressed && view.isShown && link.send("$key+")){
                held=true
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                view.isActivated=true
            }
        }
        fun finish(click:Boolean){
            view.removeCallbacks(begin)
            cancel.remove(view)
            view.isPressed=false;view.isActivated=false
            if(held){if(!link.send("$key-"))link.close()}
            else if(click)view.performClick()
            held=false
        }
        view.setOnTouchListener{v,e->
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    v.drawableHotspotChanged(e.x,e.y);v.isPressed=true
                    cancel[v]={finish(false)}
                    v.postDelayed(begin,delay.toLong())
                }
                MotionEvent.ACTION_UP->if(cancel.containsKey(v))finish(e.x in 0f..v.width.toFloat() && e.y in 0f..v.height.toFloat())
                MotionEvent.ACTION_CANCEL->finish(false)
            }
            true
        }
    }
}
