import dev.touchlink.pad.Shapes
import kotlin.math.*
fun shapeChecks(){
    check(Shapes.degrees==90f)
    val motion=(0..1850).map{Shapes.progress(it/1850f)}
    check(motion[1249]==0f && motion.last()==1f)
    check(abs(motion[1430]-.3f)<.00001f)
    val speeds=motion.zipWithNext{a,b->(b-a)*90000}
    check(speeds.last()<.1 && speeds.max() in 299f..301f)
    val frames=(1430..1850 step 10).map{motion[it]}.zipWithNext{a,b->(b-a)*9000}
    check(frames.zipWithNext().all{(a,b)->b<a})
    check(motion[1750]>.98f)
    check(motion.zipWithNext().all{(a,b)->b>=a})
    for(i in Shapes.xs.indices){
        val j=(i+Shapes.quarter)%Shapes.points
        check(abs(-Shapes.ys[i]-Shapes.xs[j])<.00001f)
        check(abs(Shapes.xs[i]-Shapes.ys[j])<.00001f)
    }
    val radius=hypot(64.075,50.317)*Shapes.logoScale
    val inside=Shapes.radii.minOf{it.min()}*cos(PI/Shapes.points)
    check(inside>radius+5)
    for(shape in Shapes.radii)for(i in shape.indices){
        val mirror=(Shapes.points*3/2-i)%Shapes.points
        check(abs(shape[i]-shape[mirror])<.001f)
    }
    check(Shapes.radii.all{it.max()<=110})
    println("Logo radius $radius, minimum interior $inside across ${Shapes.count} shapes")
}
