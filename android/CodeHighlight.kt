package dev.touchlink.pad

import android.content.Context
import android.graphics.*
import android.view.View
import com.google.zxing.ResultPoint
import com.google.zxing.qrcode.detector.FinderPattern
import kotlin.math.*

// Finder centres are bottom-left, top-left and top-right in the decoded image.
// Work in the same cropped luminance coordinates as the decoder.
class CodeHighlight(c:Context,private val colors:Palette):View(c){
    private val stroke=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
    private val dim=Paint().apply{color=0x74000000}
    private val edge=Path()
    private val shade=Path()
    private val density=resources.displayMetrics.density
    private val clearLater=Runnable{visibility=INVISIBLE}
    init{visibility=INVISIBLE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    fun mark(points:Array<ResultPoint>,cropW:Int,cropH:Int,rotation:Int,mirror:Boolean,locked:Boolean){
        if(points.size<3 || width==0 || height==0)return
        val unit=points.take(3).mapNotNull{(it as? FinderPattern)?.estimatedModuleSize}.average().toFloat()
        val distance=(ResultPoint.distance(points[0],points[1])+ResultPoint.distance(points[1],points[2]))*.5f
        if(!distance.isFinite() || distance<2f)return
        val span=if(unit.isFinite() && unit>0f) ((distance/unit-10f)/4).roundToInt().coerceIn(0,40)*4+10f else 34f
        val dst=FloatArray(8)
        val count=min(points.size,4)
        for(i in 0 until count){
            val u=points[i].x/cropW
            val v=points[i].y/cropH
            val x=when(rotation){90->1f-v;180->1f-u;270->v;else->u}
            val y=when(rotation){90->u;180->1f-v;270->1f-u;else->v}
            dst[i*2]=(if(mirror)1f-x else x)*width
            dst[i*2+1]=y*height
        }
        val mapping=Matrix()
        val src=floatArrayOf(0f,span,0f,0f,span,0f,span-3f,span-3f)
        if(!mapping.setPolyToPoly(src,0,dst,0,count))return
        // A scalloped rounded square follows the perspective of the printed code.
        val contour=FloatArray(480)
        for(i in 0 until 240){
            val a=i*(2*PI/240)
            val r=(span/2+3.5)*1.13*(1+.024*cos(16*a))/
                (cos(a).pow(10)+sin(a).pow(10)).pow(.1)
            contour[2*i]=span/2+(r*cos(a)).toFloat()
            contour[2*i+1]=span/2+(r*sin(a)).toFloat()
        }
        mapping.mapPoints(contour)
        if(!contour.all{it.isFinite()})return
        edge.rewind()
        edge.moveTo(contour[0],contour[1])
        for(i in 1 until 240)edge.lineTo(contour[2*i],contour[2*i+1])
        edge.close()
        shade.rewind()
        shade.fillType=Path.FillType.EVEN_ODD
        shade.addRect(0f,0f,width.toFloat(),height.toFloat(),Path.Direction.CW)
        shade.addPath(edge)
        removeCallbacks(clearLater)
        if(!locked)postDelayed(clearLater,450)
        if(visibility!=VISIBLE){
            visibility=VISIBLE
            alpha=0f
            animate().alpha(1f).setDuration(145).start()
        }
        invalidate()
    }
    override fun onDraw(canvas:Canvas){
        canvas.drawPath(shade,dim)
        stroke.strokeWidth=6*density;stroke.color=0x88000000.toInt()
        canvas.drawPath(edge,stroke)
        stroke.strokeWidth=3.5f*density;stroke.color=colors.primary
        canvas.drawPath(edge,stroke)
    }
    override fun onDetachedFromWindow(){removeCallbacks(clearLater);super.onDetachedFromWindow()}
}
