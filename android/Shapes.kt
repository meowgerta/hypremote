package dev.touchlink.pad

import kotlin.math.*

// All silhouettes share the same polar coordinates, so interpolating between
// them keeps the mark inside the silhouette throughout every transition.
object Shapes {
    const val count=10
    const val points=240
    const val stepMs=1850L
    const val turnMs=600L
    const val riseMs=180L
    const val quarter=points/4
    const val degrees=360f*quarter/points
    const val start=1f-1f*turnMs/stepMs
    fun progress(fraction:Float):Float {
        // Integrated smoothstep velocity: short rise, long coast to rest.
        // Velocity and acceleration are continuous at the peak and both ends.
        val elapsed=(fraction.toDouble()*stepMs-(stepMs-turnMs)).coerceIn(0.0,turnMs.toDouble())
        val rising=elapsed<riseMs
        val span=if(rising)riseMs else turnMs-riseMs
        val u=(if(rising)elapsed else turnMs-elapsed)/span
        val distance=(span.toDouble()/turnMs)*u*u*u*(2.0-u)
        return (if(rising)distance else 1.0-distance).toFloat()
    }
    const val logoScale=.8f
    val radii=Array(count){shape->
        FloatArray(points){i->
            val a=i*(2*PI/points)
            when(shape){
                0->93+5*cos(12*a)
                1->86/(cos(a).pow(6)+sin(a).pow(6)).pow(1.0/6)
                2->90+11*sin(5*a)
                3->87/(cos(a+PI/4).pow(4)+sin(a+PI/4).pow(4)).pow(.25)
                4->91+9*cos(8*a)
                5->89+12*sin(3*a)+2*cos(6*a)
                6->91+11*cos(4*a)-2*cos(8*a)
                7->93+5*cos(6*a)+1.4*cos(12*a)
                8->90+10*cos(10*a)+2*cos(20*a)
                else->92+12*cos(2*a)
            }.toFloat()
        }
    }
    val xs=FloatArray(points){cos(it*2*PI/points).toFloat()}
    val ys=FloatArray(points){sin(it*2*PI/points).toFloat()}
}
