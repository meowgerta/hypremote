package dev.touchlink.pad

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.*
import android.widget.*
import kotlin.math.*

fun Context.mdIcon(name:String, color:Int, size:Int=24):Drawable {
    val id=resources.getIdentifier("ms_$name","drawable",packageName)
    return getDrawable(id)!!.mutate().apply{setTint(color);setBounds(0,0,dp(size),dp(size))}
}
fun TextView.leading(name:String,color:Int,size:Int=22,gap:Int=10){
    setCompoundDrawables(context.mdIcon(name,color,size),null,null,null)
    compoundDrawablePadding=context.dp(gap)
}
fun TextView.actionIcon(name:String,color:Int){
    // Balance the end inset so the label and icon are centered as a unit.
    leading(name,color)
    val d=context.dp(6)
    setPadding(d,0,d,0)
    addOnLayoutChangeListener {v,l,_,r,_,_,_,_,_->
        val inset=((r-l-paint.measureText(text.toString()).toInt()-context.dp(32))/2).coerceAtLeast(d)
        if(v.paddingLeft!=inset)v.setPadding(inset,0,d,0)
    }
    gravity=Gravity.START or Gravity.CENTER_VERTICAL
}
fun Context.fieldShape(colors:Palette)=android.graphics.drawable.StateListDrawable().apply{
    addState(intArrayOf(android.R.attr.state_focused),shape(colors.surface,16).apply{setStroke(dp(2),colors.primary)})
    addState(intArrayOf(),shape(colors.surface,16).apply{setStroke(dp(1),colors.outline)})
}

// The same two tilted orbits and four-point stars frame the logo on GTK.
class Orbit(c:Context,private val colors:Palette,private val front:Boolean=true):View(c){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val spark=Path().apply{
        moveTo(0f,-1f)
        cubicTo(.12f,-.3f,.3f,-.12f,1f,0f)
        cubicTo(.3f,.12f,.12f,.3f,0f,1f)
        cubicTo(-.12f,.3f,-.3f,.12f,-1f,0f)
        cubicTo(-.3f,-.12f,-.12f,-.3f,0f,-1f)
    }
    override fun onDraw(canvas:Canvas){
        canvas.translate(width/2f,height/2f)
        val f=min(min(width/388f,height/284f),context.dp(420)/330f)
        canvas.scale(f,f)
        canvas.save();canvas.rotate(-29f)
        p.style=Paint.Style.STROKE;p.strokeWidth=1.35f;p.color=colors.primary;p.alpha=if(front)170 else 77
        canvas.drawArc(-186f,-58f,186f,58f,if(front)0f else 180f,180f,false,p)
        p.alpha=if(front)95 else 42;canvas.drawArc(-204f,-72f,204f,72f,if(front)0f else 180f,180f,false,p)
        canvas.restore()
        p.style=Paint.Style.FILL
        if(!front)return
        fun star(x:Float,y:Float,r:Float,color:Int){
            canvas.save();canvas.translate(x,y);canvas.scale(r,r)
            p.color=color;canvas.drawPath(spark,p);canvas.restore()
        }
        star(-117f,-90f,18f,colors.selection);star(-94f,-112f,7f,colors.primary)
        star(116f,88f,24f,colors.selection);star(139f,61f,8f,colors.primary)
        p.color=colors.primary
        canvas.drawCircle(85f,-93f,5f,p);canvas.drawCircle(-85f,93f,5f,p)
    }
}
class ModeIcon(c:Context,private val colors:Palette,private val icon:String):android.graphics.drawable.Drawable(){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph=c.mdIcon(icon,colors.muted)
    private val unit=c.resources.displayMetrics.density
    private var amount=0f
    private var anim:android.animation.ValueAnimator?=null
    init{setBounds(0,0,c.dp(64),c.dp(32))}
    fun select(enabled:Boolean,animate:Boolean){
        anim?.cancel()
        val end=if(enabled)1f else 0f
        if(animate && android.animation.ValueAnimator.areAnimatorsEnabled()){
            anim=android.animation.ValueAnimator.ofFloat(amount,end).apply{
                duration=220
                interpolator=android.view.animation.PathInterpolator(.2f,0f,0f,1f)
                addUpdateListener{amount=it.animatedValue as Float;invalidateSelf()};start()
            }
        }else{amount=end;invalidateSelf()}
    }
    override fun draw(canvas:Canvas){
        canvas.save();canvas.translate(bounds.exactCenterX(),bounds.exactCenterY())
        paint.color=colors.track;paint.alpha=(amount*255).toInt()
        val w=unit*(14+18*amount)
        canvas.drawRoundRect(-w,-16*unit,w,16*unit,16*unit,16*unit,paint)
        glyph.setTint(if(amount>.5f)colors.onTrack else colors.muted)
        canvas.translate(-12*unit,-12*unit);glyph.draw(canvas);canvas.restore()
    }
    override fun setAlpha(alpha:Int){}
    override fun setColorFilter(filter:ColorFilter?){}
    @Deprecated("Deprecated in Android") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

class ScanGuide(c:Context,private val colors:Palette):View(c){
    private val line=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
    private val corner=Path()
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        val a=min(w,h)*.365f
        val r=a*.19f
        corner.rewind()
        corner.moveTo(-a,-a+2*r)
        corner.lineTo(-a,-a+r);corner.quadTo(-a,-a,-a+r,-a)
        corner.lineTo(-a+2*r,-a)
    }
    override fun onDraw(canvas:Canvas){
        canvas.translate(width/2f,height/2f)
        repeat(4){
            line.strokeWidth=context.dp(6).toFloat();line.color=0x70000000
            canvas.drawPath(corner,line)
            line.strokeWidth=context.dp(4).toFloat();line.color=colors.primary
            canvas.drawPath(corner,line)
            canvas.rotate(90f)
        }
    }
}
