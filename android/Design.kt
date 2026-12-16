package dev.touchlink.pad

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.content.res.ColorStateList
import android.view.*
import android.widget.*
import kotlin.math.*

class Palette(private val c:Context, choice:Int, private val dynamic:Boolean) {
    private val fixedDark=!dynamic && android.os.Build.VERSION.SDK_INT>=31
    val night=fixedDark || when(choice){1->false;2,3->true;else->c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES}
    private fun system(name:String):Int? {
        val id=c.resources.getIdentifier("system_$name","color","android")
        if(id==0)return null
        return runCatching{c.getColor(id)}.getOrNull()?.takeIf{Color.alpha(it)==255}
    }
    private fun tone(role:String,group:String,light:Int,dark:Int,l:String,d:String,darkMode:Boolean=night):Int{
        if(dynamic && android.os.Build.VERSION.SDK_INT>=31){
            if(android.os.Build.VERSION.SDK_INT>=34){
                system(role+if(darkMode)"_dark" else "_light")?.let{return it}
            }
            system(group+"_"+if(darkMode)dark else light)?.let{return it}
        }
        return Color.parseColor(if(darkMode)d else l)
    }
    val bg=if(choice==3 && !fixedDark)Color.BLACK else tone("surface","neutral1",10,900,"#F8F9FB","#101113")
    val surface=tone("surface_container","neutral1",50,800,"#ECEEF2","#1D1E21")
    val panel=tone("surface_container_highest","neutral2",100,700,"#DFE1E6","#2A2B30")
    val ink=tone("on_surface","neutral1",900,100,"#191A1D","#F3F3F4")
    val muted=tone("on_surface_variant","neutral2",700,200,"#505157","#BCBDC3")
    val primary=tone("primary","accent1",600,200,"#44474F","#E3E4E9")
    val onPrimary=tone("on_primary","accent1",0,800,"#FFFFFF","#17181B")
    val tint=tone("primary_container","accent1",100,700,"#E1E2E6","#36383E")
    val onTint=tone("on_primary_container","accent1",900,100,"#202126","#E1E2E6")
    val pop=tone("tertiary_container","accent3",100,700,"#D9DBE3","#42454C")
    val onPop=tone("on_tertiary_container","accent3",900,100,"#27282F","#F3F3F6")
    val track=tone("secondary_container","accent2",100,700,"#BEC0C6","#54565D")
    val onTrack=tone("on_secondary_container","accent2",900,100,"#182338","#EEF0FA")
    val outline=tone("outline_variant","neutral2",200,600,"#C5C6D0","#43464F")
    val low=tone("surface_container_low","neutral1",40,850,"#F1F3FA","#181A1F")
    val high=tone("surface_container_high","neutral1",80,750,"#E7EAF2","#26282E")
    val danger=tone("error","accent3",600,200,"#BA1A1A","#FFB4AB")
    val lightSample=tone("surface_container_high","neutral1",80,750,"#E7EAF2","#26282E",false)
    val darkSample=tone("surface_container_high","neutral1",80,750,"#E7EAF2","#26282E",true)
    // Keep the white monogram readable even when the light scheme is active.
    val logoBase=tone("primary_container","accent1",100,700,"#E1E2E6","#36383E",true).let {
        if(Color.luminance(it)>.15f)android.graphics.Color.rgb(Color.red(it)/2,Color.green(it)/2,Color.blue(it)/2) else it
    }
    val selection=tone("tertiary","accent3",600,200,"#494B54","#E3E4E9")
    val onSelection=tone("on_tertiary","accent3",0,800,"#FFFFFF","#191A1C")
}

fun Context.dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
fun Context.shape(c:Int,r:Int=24,end:Int=r):GradientDrawable=GradientDrawable().apply {
    setColor(c)
    val a=dp(r).toFloat();val b=dp(end).toFloat()
    if(r==end)cornerRadius=a else cornerRadii=floatArrayOf(a,a,b,b,b,b,a,a)
}
fun Context.pressable(c:Int,r:Int=24,end:Int=r):Drawable {
    val a=dp(r).toFloat();val b=dp(end).toFloat()
    return GrainRipple(c,floatArrayOf(a,a,b,b,b,b,a,a),resources.displayMetrics.density)
}

class PointerArt(c:Context,private val colors:Palette,private val large:Boolean):View(c) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val star=Path()
    private val fill=colors.logoBase
    private var lastShape=0f
    private var spin=0f
    private var animator:android.animation.ValueAnimator?=null
    private var paused=false
    private var playTime=0L
    private fun outlineAt(phase:Float){
        val idx=phase.toInt()%Shapes.count
        val next=(idx+1)%Shapes.count
        val mix=Shapes.progress(phase-phase.toInt())
        lastShape=idx+mix
        spin=Shapes.degrees*mix
        star.rewind()
        val from=Shapes.radii[idx]
        val to=Shapes.radii[next]
        for(i in from.indices){
            // Reindex the destination by a quarter turn so even odd-lobed shapes settle upright.
            val r=from[i]*(1-mix)+to[(i+Shapes.quarter)%Shapes.points]*mix
            val x=Shapes.xs[i]*r
            val y=Shapes.ys[i]*r
            if(i==0)star.moveTo(x,y)else star.lineTo(x,y)
        }
        star.close()
    }
    init{outlineAt(0f)}
    fun enablePause(){
        val prefs=context.getSharedPreferences("logo",Context.MODE_PRIVATE)
        paused=prefs.getBoolean("paused",false)
        if(paused){
            playTime=prefs.getLong("time",0)
            outlineAt(playTime.toFloat()/Shapes.stepMs)
        }
        fun label(){
            contentDescription=if(paused)tr("Продолжить анимацию", "Resume animation") else tr("Приостановить анимацию", "Pause animation")
        }
        label()
        isFocusable=true
        setOnClickListener {
            if(!android.animation.ValueAnimator.areAnimatorsEnabled())return@setOnClickListener
            paused=!paused
            if(paused)stopMotion() else startMotion()
            prefs.edit().putBoolean("paused",paused).putLong("time",playTime).apply()
            label()
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        setOnTouchListener { _,e ->
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    val radius=min(min(width,height),context.dp(300))*.5f
                    if(hypot(e.x-width/2f,e.y-height/2f)>radius)return@setOnTouchListener true
                    isPressed=true
                    performClick()
                    animate().scaleX(.92f).scaleY(.92f).setDuration(95).start()
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    isPressed=false
                    animate().scaleX(1f).scaleY(1f).setDuration(170).start()
                }
            }
            true
        }
    }
    private fun startMotion(){
        if(!large || paused || animator!=null || !android.animation.ValueAnimator.areAnimatorsEnabled())return
        animator=android.animation.ValueAnimator.ofFloat(0f,Shapes.count.toFloat()).apply{
            duration=Shapes.stepMs*Shapes.count
            repeatCount=android.animation.ValueAnimator.INFINITE
            interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener{
                val phase=it.animatedValue as Float
                if(phase-phase.toInt()>=Shapes.start || lastShape!=(phase.toInt()%Shapes.count).toFloat()){
                    outlineAt(phase)
                    invalidate()
                }
            }
            start()
            currentPlayTime=playTime
        }
    }
    private fun stopMotion(){
        animator?.let{playTime=it.currentPlayTime%it.duration;it.cancel()}
        animator=null
    }
    override fun onVisibilityAggregated(visible:Boolean){
        super.onVisibilityAggregated(visible)
        if(visible)startMotion() else stopMotion()
    }
    override fun onDetachedFromWindow(){
        stopMotion()
        super.onDetachedFromWindow()
    }
    private val monogram=Path().apply{
        moveTo(-64.075f,35.483f)
        lineTo(-64.075f,-50.317f)
        lineTo(-48.377f,-50.317f)
        lineTo(-48.377f,-28.627f)
        lineTo(-49.336f,-17.962f)
        lineTo(-48.377f,-17.962f)
        cubicTo(-46.619f,-20.758f,-44.103f,-23.035f,-40.827f,-24.793f)
        cubicTo(-37.472f,-26.63f,-33.797f,-27.549f,-29.803f,-27.549f)
        cubicTo(-24.77f,-27.549f,-20.536f,-26.51f,-17.101f,-24.433f)
        cubicTo(-13.666f,-22.436f,-11.109f,-19.56f,-9.431f,-15.805f)
        cubicTo(-7.674f,-12.051f,-6.795f,-7.617f,-6.795f,-2.504f)
        lineTo(-6.795f,35.483f)
        lineTo(-22.493f,35.483f)
        lineTo(-22.493f,-0.587f)
        cubicTo(-22.493f,-3.303f,-23.012f,-5.54f,-24.051f,-7.297f)
        cubicTo(-25.01f,-9.135f,-26.368f,-10.533f,-28.125f,-11.491f)
        cubicTo(-29.803f,-12.45f,-31.8f,-12.929f,-34.117f,-12.929f)
        cubicTo(-36.913f,-12.929f,-39.39f,-12.13f,-41.547f,-10.533f)
        cubicTo(-43.703f,-9.015f,-45.381f,-6.938f,-46.579f,-4.301f)
        cubicTo(-47.778f,-1.665f,-48.377f,1.251f,-48.377f,4.446f)
        lineTo(-48.377f,35.483f)
        lineTo(-64.075f,35.483f)
        close()
        moveTo(-20.625f,35.515f)
        lineTo(-20.625f,-13.039f)
        lineTo(-14.575f,-12.642f)
        lineTo(-8.25f,-12.546f)
        lineTo(-7.371f,-12.546f)
        lineTo(-6.508f,-12.546f)
        cubicTo(-5.359f,-14.27f,-3.958f,-15.779f,-2.306f,-17.072f)
        cubicTo(-0.653f,-18.365f,1.214f,-19.371f,3.298f,-20.089f)
        cubicTo(5.453f,-20.808f,7.752f,-21.167f,10.195f,-21.167f)
        cubicTo(14.217f,-21.167f,17.63f,-20.233f,20.432f,-18.365f)
        cubicTo(23.306f,-16.497f,25.317f,-14.199f,26.467f,-11.469f)
        cubicTo(28.119f,-14.127f,30.454f,-16.39f,33.471f,-18.258f)
        cubicTo(36.56f,-20.197f,40.368f,-21.167f,44.894f,-21.167f)
        cubicTo(51.288f,-21.167f,56.065f,-19.227f,59.226f,-15.348f)
        cubicTo(62.459f,-11.469f,64.075f,-6.296f,64.075f,0.17f)
        lineTo(64.075f,35.515f)
        lineTo(50.066f,35.515f)
        lineTo(50.066f,2.756f)
        cubicTo(50.066f,-0.764f,49.24f,-3.422f,47.588f,-5.218f)
        cubicTo(45.935f,-7.086f,43.708f,-8.02f,40.906f,-8.02f)
        cubicTo(38.464f,-8.02f,36.309f,-7.338f,34.441f,-5.973f)
        cubicTo(32.645f,-4.68f,31.244f,-2.848f,30.238f,-0.477f)
        cubicTo(29.304f,1.894f,28.837f,4.66f,28.837f,7.82f)
        lineTo(28.837f,35.515f)
        lineTo(14.721f,35.515f)
        lineTo(14.721f,2.756f)
        cubicTo(14.721f,-0.764f,13.858f,-3.422f,12.134f,-5.218f)
        cubicTo(10.482f,-7.086f,8.111f,-8.02f,5.022f,-8.02f)
        cubicTo(2.723f,-8.02f,0.676f,-7.338f,-1.12f,-5.973f)
        cubicTo(-2.845f,-4.68f,-4.173f,-2.848f,-5.107f,-0.477f)
        cubicTo(-6.041f,1.894f,-6.508f,4.66f,-6.508f,7.82f)
        lineTo(-6.508f,35.515f)
        lineTo(-20.625f,35.515f)
        close()
    }
    override fun onDraw(canvas:Canvas){
        canvas.translate(width/2f,height/2f)
        val u=min(min(width,height),context.dp(if(large)300 else 108))/220f
        canvas.scale(u,u)
        p.color=fill
        canvas.save()
        canvas.rotate(spin)
        canvas.drawPath(star,p)
        canvas.restore()
        canvas.scale(Shapes.logoScale,Shapes.logoScale)
        p.color=Color.WHITE
        // Preserve the original circle and the asymmetric overhang in hm4.svg.
        p.alpha=60
        canvas.drawCircle(-0.275f,4.133f,55f,p)
        p.alpha=255
        canvas.drawPath(monogram,p)
    }
}
class PadGrid(c:Context, private val colors:Palette):View(c) {
    private val dot=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=colors.primary;alpha=72}
    override fun onDraw(canvas:Canvas){
        val step=context.dp(22)
        for(x in width/2%step until width step step)for(y in height/2%step until height step step){
            if(x>step/2 && y>step/2 && x<width-step/2 && y<height-step/2)
                canvas.drawCircle(x.toFloat(),y.toFloat(),step*.066f,dot)
        }
    }
}
class PadSurface(c:Context,private val colors:Palette):View(c) {
    private val ring=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=colors.primary;alpha=95}
    var point:PointF?=null
        set(value){field=value;invalidate()}
    override fun onDraw(canvas:Canvas){
        val step=context.dp(22)
        point?.let{canvas.drawCircle(it.x,it.y,step*1.35f,ring)}
    }
}
