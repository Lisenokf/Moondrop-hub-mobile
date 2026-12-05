package dev.hubmobile

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

internal val DockClearance=84.dp

/** Only the background layer is blurred. Icons/labels are drawn afterwards, sharp.
 * No baked-in colored gradient: the captured source supplies spatial color.
 */
@Composable
internal fun FloatingNav(hazeState:HazeState,labels:List<String>,selected:Int,select:(Int)->Unit,modifier:Modifier=Modifier){
    val scheme=MaterialTheme.colorScheme
    val dark=scheme.surface.luminance()<.5f
    val shape=RoundedCornerShape(34.dp)
    val position=animateFloatAsState(targetValue=selected.toFloat(),animationSpec=spring(dampingRatio=.82f,stiffness=380f),label="Floating dock selection")
    val fallback=scheme.surfaceContainerHigh.copy(alpha=.96f)
    val glass=if(Build.VERSION.SDK_INT>=31){
        Modifier.hazeChild(state=hazeState,style=HazeStyle(
            backgroundColor=scheme.surface,
            tints=listOf(HazeTint(scheme.surface.copy(alpha=if(dark).42f else .62f))),
            blurRadius=22.dp,
            noiseFactor=0f,
            fallbackTint=HazeTint(fallback)
        ))
    }else Modifier.background(fallback)
    Box(modifier.widthIn(max=520.dp).fillMaxWidth().height(64.dp)
        .shadow(8.dp,shape,clip=false).clip(shape).then(glass)
        .border(1.dp,Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha=if(dark).20f else .15f),scheme.onSurface.copy(alpha=.06f))),shape)
        .padding(horizontal=6.dp,vertical=5.dp)){
        // A single glass selection follows the animated index, independent of
        // tab composition and touch targets. Only this foreground layer animates.
        Row(Modifier.fillMaxSize().drawBehind{
            val bounds=DockIndicatorGeometry.bounds(size.width,3.dp.toPx(),labels.size,position.value,selected,layoutDirection==LayoutDirection.Rtl)
            if(bounds.width>0f){
                val radius=minOf(25.dp.toPx(),size.height/2,bounds.width/2)
                drawRoundRect(scheme.primary.copy(alpha=if(dark).17f else .12f),
                    topLeft=Offset(bounds.left,0f),size=Size(bounds.width,size.height),cornerRadius=CornerRadius(radius,radius))
            }
        },horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically){
            labels.forEachIndexed{i,label->
                val active=i==selected
                val col by animateColorAsState(if(active)scheme.primary else scheme.onSurface,animationSpec=tween(180),label="Dock icon tint")
                val itemShape=RoundedCornerShape(25.dp)
                Column(Modifier.weight(1f).fillMaxHeight().clip(itemShape)
                    .clickable(role=Role.Tab){select(i)}.semantics{this.selected=active},
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    NavGlyph(i,col,Modifier.size(24.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(label,color=col,fontSize=10.sp,maxLines=1)
                }
            }
        }
    }
}
