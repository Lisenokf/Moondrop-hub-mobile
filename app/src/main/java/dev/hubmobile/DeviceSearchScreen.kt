package dev.hubmobile
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable internal fun DeviceSearchScreen(status:String,details:String,busy:Boolean,connected:Boolean,retry:()->Unit,close:()->Unit){
    BackHandler{close()}
    val accent=MaterialTheme.colorScheme.primary
    val transition=rememberInfiniteTransition(label="USB scan")
    val phase by transition.animateFloat(0f,1f,infiniteRepeatable(tween(1900,easing=LinearEasing)),label="pulse")
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Text("Hub Mobile",style=MaterialTheme.typography.titleLarge)
        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
            Canvas(Modifier.fillMaxSize()){
                val radius=min(size.width,size.height)*.46f
                for(i in 0..3){val t=(phase+i*.25f)%1f;drawCircle(accent.copy(alpha=(1-t)*.24f+.035f),radius*(.35f+.65f*t),center,style=Stroke(1.dp.toPx()))}
            }
            Column(Modifier.fillMaxWidth(.65f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(if(connected)"FreeDSP Mini" else "Поиск устройств",style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center)
                Text(status,style=MaterialTheme.typography.bodyMedium,textAlign=TextAlign.Center)
                if(connected)Text(details,style=MaterialTheme.typography.labelSmall)
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth(.7f))
            }
        }
        if(!busy)OutlinedButton(retry,Modifier.fillMaxWidth()){Text(if(connected)"Считать заново" else "Повторить поиск")}
        TextButton(close,Modifier.fillMaxWidth()){Text(if(connected)"К редактору" else "Продолжить без устройства")}
        Text("USB · только чтение",style=MaterialTheme.typography.labelSmall)
    }
}
