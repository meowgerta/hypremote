package dev.touchlink.pad

import android.app.Activity
import android.os.Build
import android.view.*
import android.widget.FrameLayout
import android.window.*

/** Only register for internal destinations. Android owns the root-to-launcher gesture. */
class PageBack(private val activity:Activity,private val stage:FrameLayout,
               private val screen:()->View, private val previous:()->View,private val commit:()->Unit){
    private var unregister:(()->Unit)?=null
    private var under:View?=null
    private var current:View?=null

    fun enable(value:Boolean){
        clear()
        if(!value){unregister?.invoke();unregister=null}
        else if(unregister==null && Build.VERSION.SDK_INT>=33)unregister=Api33.register(activity,this)
    }
    fun clear(){
        val page=current
        current=null
        if(page!=null){
            page.animate().cancel()
            page.translationX=0f;page.scaleX=1f;page.scaleY=1f
            page.elevation=0f;page.clipToOutline=false;page.outlineProvider=ViewOutlineProvider.BACKGROUND
        }
        under?.let{it.animate().cancel();stage.removeView(it);it.alpha=1f;it.translationX=0f}
        under=null
    }
    private fun begin(){
        clear()
        val page=screen()
        val target=previous()
        page.clearAnimation()
        current=page;under=target
        target.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        stage.addView(target,0,FrameLayout.LayoutParams(-1,-1))
        page.outlineProvider=object:ViewOutlineProvider(){
            override fun getOutline(v:View,o:android.graphics.Outline){
                o.setRoundRect(0,0,v.width,v.height,activity.dp(25).toFloat())
            }
        }
        page.clipToOutline=true
        page.elevation=activity.dp(9).toFloat()
        progress(0f)
    }
    private fun progress(f:Float){
        val page=current?:return
        val t=f.coerceIn(0f,1f)
        page.translationX=t*page.width*.64f
        page.scaleX=1-.075f*t;page.scaleY=page.scaleX
        under?.alpha=.65f+.35f*t
        under?.translationX=-(1-t)*page.width*.12f
    }
    private fun cancel(){
        val page=current?:return
        page.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(145).withEndAction{clear()}.start()
    }
    fun goBack(){
        if(current!=null)return
        if(!android.animation.ValueAnimator.areAnimatorsEnabled() || screen().width==0){commit();return}
        begin()
        finish()
    }
    private fun finish(){
        val page=current
        if(page==null){goBack();return}
        page.animate().translationX(page.width.toFloat()).setDuration(150).withEndAction{
            if(current===page){clear();commit()}
        }.start()
        under?.animate()?.translationX(0f)?.alpha(1f)?.setDuration(130)?.start()
    }
    private object Api33 {
        fun register(a:Activity,b:PageBack):()->Unit{
            val d=a.onBackInvokedDispatcher
            val cb=if(Build.VERSION.SDK_INT>=34)Api34.callback(b) else OnBackInvokedCallback{b.finish()}
            d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb)
            return {d.unregisterOnBackInvokedCallback(cb)}
        }
    }
    private object Api34{
        fun callback(b:PageBack):OnBackInvokedCallback=object:OnBackAnimationCallback{
            override fun onBackStarted(event:BackEvent){b.begin()}
            override fun onBackProgressed(event:BackEvent){b.progress(event.progress)}
            override fun onBackCancelled(){b.cancel()}
            override fun onBackInvoked(){b.finish()}
        }
    }
}
