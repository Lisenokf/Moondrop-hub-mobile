package dev.hubmobile
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import kotlin.math.*

@Composable internal fun FilterGlyph(type:Int,color:Color,modifier:Modifier=Modifier){
    Canvas(modifier.semantics{contentDescription=listOf("Выключен","Нижняя полка","Пиковый","Верхняя полка","Low Pass","High Pass").getOrElse(type){"Фильтр"}}){
        val w=size.width;val h=size.height;val p=Path()
        fun m(x:Float,y:Float)=p.moveTo(w*x,h*y)
        fun l(x:Float,y:Float)=p.lineTo(w*x,h*y)
        fun c(x:Float,y:Float,x2:Float,y2:Float,x3:Float,y3:Float)=p.cubicTo(w*x,h*y,w*x2,h*y2,w*x3,h*y3)
        when(type){
            1->{m(.06f,.23f);l(.28f,.23f);c(.44f,.23f,.56f,.72f,.72f,.72f);l(.94f,.72f)}
            2->{m(.06f,.72f);l(.24f,.72f);c(.38f,.72f,.36f,.20f,.5f,.20f);c(.64f,.20f,.62f,.72f,.76f,.72f);l(.94f,.72f)}
            3->{m(.06f,.72f);l(.28f,.72f);c(.44f,.72f,.56f,.23f,.72f,.23f);l(.94f,.23f)}
            4->{m(.06f,.23f);l(.43f,.23f);c(.65f,.23f,.72f,.52f,.94f,.9f)}
            5->{m(.06f,.9f);c(.28f,.52f,.35f,.23f,.57f,.23f);l(.94f,.23f)}
            else->{m(.06f,.5f);l(.94f,.5f)}
        };drawPath(p,color,style=Stroke(width=h*.095f,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}
@Composable internal fun NavGlyph(index:Int,color:Color,modifier:Modifier=Modifier){
    Canvas(modifier){val u=min(size.width,size.height)/24;val p=Path();fun pt(x:Float,y:Float)=Offset(x*u,y*u)
        fun line(x:Float,y:Float,x2:Float,y2:Float){drawLine(color,pt(x,y),pt(x2,y2),1.6f*u,StrokeCap.Round)}
        when(index){
            0->{for((x,y) in listOf(5f to 8f,12f to 15f,19f to 10f)){line(x,3f,x,y-2);line(x,y+2,x,21f);drawCircle(color,2.1f*u,pt(x,y),style=Stroke(1.6f*u))}}
            1->{line(3f,3f,3f,21f);line(3f,21f,21f,21f);p.moveTo(5*u,15*u);p.cubicTo(9*u,4*u,12*u,18*u,15*u,10*u);p.lineTo(21*u,5*u);drawPath(p,color,style=Stroke(1.6f*u,cap=StrokeCap.Round))}
            2->{p.moveTo(3*u,7*u);p.lineTo(3*u,19*u);p.lineTo(21*u,19*u);p.lineTo(21*u,7*u);p.lineTo(12*u,7*u);p.lineTo(10*u,4*u);p.lineTo(3*u,4*u);p.close();drawPath(p,color,style=Stroke(1.6f*u,join=StrokeJoin.Round))}
            else->{for(i in 0 until 40){val angle=2*PI*i/40;val r=if(i%5 in 1..3)10.0 else 8.0;val x=(12+r*cos(angle)).toFloat()*u;val y=(12+r*sin(angle)).toFloat()*u;if(i==0)p.moveTo(x,y)else p.lineTo(x,y)};p.close();drawPath(p,color,style=Stroke(1.5f*u,join=StrokeJoin.Round));drawCircle(color,3.2f*u,pt(12f,12f),style=Stroke(1.5f*u))}
        }
    }
}

/** Compact outlined actions, with accessible labels in both preset views. */
@Composable internal fun PresetActionGlyph(action:String,label:String){
    val color=LocalContentColor.current
    Canvas(Modifier.size(24.dp).semantics{contentDescription=label}){
        val u=min(size.width,size.height)/24f
        fun pt(x:Float,y:Float)=Offset(x*u,y*u)
        fun line(x:Float,y:Float,x2:Float,y2:Float){drawLine(color,pt(x,y),pt(x2,y2),1.8f*u,StrokeCap.Round)}
        fun path(vararg points:Pair<Float,Float>){
            val p=Path();points.forEachIndexed{i,v->if(i==0)p.moveTo(v.first*u,v.second*u)else p.lineTo(v.first*u,v.second*u)}
            drawPath(p,color,style=Stroke(1.8f*u,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
        when(action){
            "editor"->for((x,y) in listOf(5f to 8f,12f to 16f,19f to 10f)){
                line(x,3f,x,y-2.5f);line(x,y+2.5f,x,21f);drawCircle(color,2.1f*u,pt(x,y),style=Stroke(1.8f*u))
            }
            "apply"->path(4f to 12f,9f to 17f,20f to 6f)
            "rename"->{
                // Letter A and a text insertion (I-beam) cursor.
                path(2.5f to 19f,7f to 5f,11.5f to 19f)
                line(4.5f,13.5f,9.5f,13.5f)
                line(17.5f,4f,17.5f,20f)
                line(14f,4f,21f,4f);line(14f,20f,21f,20f)
            }
            "export"->{line(12f,3f,12f,15f);path(7f to 10f,12f to 15f,17f to 10f);path(4f to 15f,4f to 21f,20f to 21f,20f to 15f)}
            "delete"->{line(3f,6f,21f,6f);path(9f to 6f,9f to 3f,15f to 3f,15f to 6f);path(6f to 6f,7f to 21f,17f to 21f,18f to 6f);line(10f,10f,10f,17f);line(14f,10f,14f,17f)}
            "wave"->{val p=Path();p.moveTo(2*u,12*u);p.cubicTo(5*u,2*u,9*u,2*u,12*u,12*u);p.cubicTo(15*u,22*u,19*u,22*u,22*u,12*u);drawPath(p,color,style=Stroke(1.8f*u,cap=StrokeCap.Round))}
            else->{line(5f,5f,19f,19f);line(19f,5f,5f,19f)}
        }
    }
}
