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
@Composable private fun Screen(){
 val context=LocalContext.current;val prefs=remember{context.getSharedPreferences("targets",0)}
 var names by remember{mutableStateOf(prefs.getStringSet("names",emptySet())?.toList().orEmpty())}
 var input by remember{mutableStateOf("")};var interval by remember{mutableIntStateOf(prefs.getInt("interval",5))}
 var running by remember{mutableStateOf(prefs.getBoolean("running",false))}
 MaterialTheme{Column(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text("뽐뿌 증권포럼 새 글 알림",style=MaterialTheme.typography.headlineSmall);Text("관심 작성자 최대 5명")
  OutlinedTextField(input,{input=it},label={Text("뽐뿌 닉네임")},singleLine=true,modifier=Modifier.fillMaxWidth())
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   Button(enabled=input.trim().isNotEmpty()&&names.size<5&&input.trim() !in names,onClick={names=(names+input.trim()).distinct().take(5);prefs.edit().putStringSet("names",names.toSet()).apply();input=""}){Text("추가")}
   OutlinedButton(onClick={interval=when(interval){3->5;5->10;else->3};prefs.edit().putInt("interval",interval).apply()}){Text("확인 주기: "+interval+"분")}
  }
  Button(modifier=Modifier.fillMaxWidth(),onClick={
   val i=Intent(context,MonitorService::class.java)
   if(running){i.action=MonitorService.ACTION_STOP;context.startService(i);running=false}else{ContextCompat.startForegroundService(context,i);running=true}
   prefs.edit().putBoolean("running",running).apply()
  }){Text(if(running)"모니터링 중지" else "모니터링 시작")}
  Text(if(running)"백그라운드 모니터링 실행 중" else "모니터링 중지 상태")
  LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)){items(names){name->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(name,Modifier.weight(1f));TextButton(onClick={names=names-name;prefs.edit().putStringSet("names",names.toSet()).apply()}){Text("삭제")}}}}
  Text("첫 실행은 현재 게시글을 기준 목록으로 저장합니다. 이후 등록한 닉네임의 새 글부터 알림을 보냅니다. 알림 권한을 허용하고 배터리 최적화 예외를 설정하면 더 안정적입니다.",style=MaterialTheme.typography.bodySmall)
  Text("게시판: 뽐뿌 증권포럼",style=MaterialTheme.typography.labelSmall)
 }}
}