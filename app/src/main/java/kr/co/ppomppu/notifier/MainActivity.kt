package kr.co.ppomppu.notifier
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
class MainActivity:ComponentActivity(){
 private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS);setContent{Screen()}}
}
private fun intervalLabel(minutes:Int)=when(minutes){60->"1시간";120->"2시간";180->"3시간";else->"${minutes}분"}
@Composable private fun Screen(){
 val context=LocalContext.current;val prefs=remember{context.getSharedPreferences("targets",0)}
 var names by remember{mutableStateOf(prefs.getStringSet("names",emptySet())?.toList().orEmpty().sorted())}
 var input by remember{mutableStateOf("")};val intervalOptions=listOf(3,5,10,60,120,180);var dayInterval by remember{mutableIntStateOf(prefs.getInt("day_interval",prefs.getInt("interval",5)).let{if(it in intervalOptions)it else 5})};var nightInterval by remember{mutableIntStateOf(prefs.getInt("night_interval",120).let{if(it in intervalOptions)it else 120})};var pages by remember{mutableIntStateOf(prefs.getInt("pages",3).let{if(it in listOf(1,3,5))it else 3})}
 var running by remember{mutableStateOf(prefs.getBoolean("running",false))}
 val normalized=input.trim()
 MaterialTheme{Column(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Text("뽐뿌 증권포럼 새 글 알림",style=MaterialTheme.typography.headlineSmall)
  Text("관심 작성자 ${names.size}/20명")
  OutlinedTextField(input,{input=it},label={Text("뽐뿌 닉네임")},singleLine=true,modifier=Modifier.fillMaxWidth())
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   Button(enabled=normalized.isNotEmpty()&&names.size<20&&normalized !in names,onClick={
    names=(names+normalized).distinct().sorted()
    prefs.edit().putStringSet("names",names.toSet()).apply();input=""
   }){Text("추가")}
   OutlinedButton(onClick={dayInterval=intervalOptions[(intervalOptions.indexOf(dayInterval)+1)%intervalOptions.size];prefs.edit().putInt("day_interval",dayInterval).apply()}){Text("주간(06~24시): "+intervalLabel(dayInterval))}
  }
  OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={pages=when(pages){1->3;3->5;else->1};prefs.edit().putInt("pages",pages).apply()}){
   Text("확인 페이지: "+pages+"페이지 (눌러서 변경)")
  }
  OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={nightInterval=intervalOptions[(intervalOptions.indexOf(nightInterval)+1)%intervalOptions.size];prefs.edit().putInt("night_interval",nightInterval).apply()}){
   Text("야간(00~06시): "+intervalLabel(nightInterval))
  }
  if(names.size>=20)Text("감시 인원 20명에 도달했습니다. 한 명을 삭제하면 추가할 수 있습니다.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
  Button(modifier=Modifier.fillMaxWidth(),onClick={
   val i=Intent(context,MonitorService::class.java)
   if(running){i.action=MonitorService.ACTION_STOP;context.startService(i);running=false}else{ContextCompat.startForegroundService(context,i);running=true}
   prefs.edit().putBoolean("running",running).apply()
  }){Text(if(running)"모니터링 중지" else "모니터링 시작")}
  Text(if(running)"백그라운드 모니터링 실행 중" else "모니터링 중지 상태")
  Text("등록된 닉네임 (삭제 버튼으로 목록에서 제거)",style=MaterialTheme.typography.titleSmall)
  LazyColumn(modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){items(names,key={it}){name->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    Text(name,Modifier.weight(1f))
    TextButton(onClick={names=names-name;prefs.edit().putStringSet("names",names.toSet()).apply()}){Text("삭제")}
   }
   HorizontalDivider()
  }}
  Text("주간 06:00~24:00 · 야간 00:00~06:00 · 최신 글부터 ${pages}페이지 확인 · 첫 실행은 기존 글을 기준 목록으로 저장 · 알림 권한과 배터리 최적화 예외를 확인해 주세요.",style=MaterialTheme.typography.bodySmall)
  Text("게시판: 뽐뿌 증권포럼",style=MaterialTheme.typography.labelSmall)
 }}
}