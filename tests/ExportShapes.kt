import dev.touchlink.pad.Shapes
import java.io.DataOutputStream
fun main(args:Array<String>){
    val bytes=java.io.ByteArrayOutputStream()
    DataOutputStream(bytes).use{out->
        with(Shapes){
            out.writeInt(count);out.writeInt(points);out.writeInt(stepMs.toInt());out.writeInt(turnMs.toInt())
            out.writeFloat(logoScale)
            for(row in radii)row.forEach(out::writeFloat)
            for(t in 0..turnMs)out.writeFloat(progress((stepMs-turnMs+t).toFloat()/stepMs))
        }
    }
    val file=java.io.File(args.first())
    if(args.size>1)check(file.readBytes().contentEquals(bytes.toByteArray())){"Run tests/export-shapes.sh"}
    else file.writeBytes(bytes.toByteArray())
}
