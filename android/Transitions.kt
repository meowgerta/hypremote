package dev.touchlink.pad

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.*

fun reveal(v:View, offset:Int=0) {
    v.clearAnimation()
    if(!ValueAnimator.areAnimatorsEnabled())return
    val change=AnimationSet(false).apply {
        addAnimation(AlphaAnimation(.18f,1f).apply{duration=155})
        if(offset!=0)addAnimation(TranslateAnimation(v.context.dp(offset).toFloat(),0f,0f,0f).apply{
            interpolator=PathInterpolator(.2f,0f,0f,1f);duration=255
        }) else addAnimation(ScaleAnimation(.94f,1f,.94f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{
            duration=190;interpolator=DecelerateInterpolator()
        })
    }
    v.startAnimation(change)
}
