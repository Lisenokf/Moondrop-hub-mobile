package dev.hubmobile

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically){
            labels.forEachIndexed{i,label->
                val active=i==selected
                val col=if(active)scheme.primary else scheme.onSurface
                val itemShape=RoundedCornerShape(25.dp)
                Column(Modifier.weight(1f).fillMaxHeight().clip(itemShape)
                    .background(if(active)scheme.primary.copy(alpha=if(dark).17f else .12f)else Color.Transparent)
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
