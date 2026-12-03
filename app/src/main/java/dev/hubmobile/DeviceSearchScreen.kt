package dev.hubmobile
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.*

internal data class DiscoveredUsb(val key:String,val name:String,val permitted:Boolean)

@Composable internal fun DeviceSearchScreen(status:String,devices:List<DiscoveredUsb>,busy:Boolean,selectedKey:String?,retry:()->Unit,connect:(String)->Unit,close:()->Unit){
    BackHandler(enabled=!busy){close()}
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
            Column(Modifier.fillMaxWidth(.8f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(if(busy)"Подключение" else if(devices.isEmpty())"Поиск устройств" else "Устройства найдены",style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center)
                Text(status,style=MaterialTheme.typography.bodyMedium,textAlign=TextAlign.Center)
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth(.7f))
            }
        }
        if(devices.isNotEmpty()){
            Text("Доступные USB-устройства",Modifier.fillMaxWidth().padding(bottom=6.dp),style=MaterialTheme.typography.labelMedium)
            LazyColumn(Modifier.heightIn(max=140.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                items(devices,key={it.key}){d->
                    OutlinedButton(onClick={connect(d.key)},enabled=!busy,modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(12.dp)){
                        Column(Modifier.weight(1f)){Text(d.name,style=MaterialTheme.typography.titleSmall);Text(if(d.permitted)"USB-доступ выдан" else "Нажмите для подключения",style=MaterialTheme.typography.labelSmall)}
                        Text(if(busy&&d.key==selectedKey)"…" else "›",fontSize=20.sp)
                    }
                }
            }
        }
        if(!busy)TextButton(retry,Modifier.fillMaxWidth()){Text("Обновить список")}
        TextButton(close,Modifier.fillMaxWidth(),enabled=!busy){Text("Перейти в редактор")}
        Text("USB · только чтение",style=MaterialTheme.typography.labelSmall)
    }
}
