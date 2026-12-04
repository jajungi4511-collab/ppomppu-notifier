package kr.co.ppomppu.notifier

import android.Manifest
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
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { MonitorScreen() }
    }
}

@Composable
private fun MonitorScreen() {
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("targets", 0)
    var names by remember { mutableStateOf(prefs.getStringSet("names", setOf("DENMARK"))!!.toList()) }
    var newName by remember { mutableStateOf("") }
    var interval by remember { mutableIntStateOf(3) }
    var running by remember { mutableStateOf(false) }
    MaterialTheme {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("뽐뿌 증권포럼 새 글 알림", style = MaterialTheme.typography.headlineSmall)
            Text("관심 작성자를 등록하고 알림 주기를 설정하세요.")
            OutlinedTextField(newName, { newName = it }, label = { Text("뽐뿌 닉네임") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val n = newName.trim()
                    if (n.isNotEmpty() && n !in names) {
                        names = names + n
                        prefs.edit().putStringSet("names", names.toSet()).apply()
                    }
                    newName = ""
                }) { Text("추가") }
                Button(onClick = { interval = when(interval) { 3 -> 5; 5 -> 10; else -> 3 } }) { Text("주기: ${interval}분") }
            }
            Button(onClick = { running = !running }) { Text(if (running) "모니터링 일시정지" else "모니터링 시작") }
            Text(if (running) "실행 상태(화면 내 설정)" else "일시정지 상태")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(names) { name ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name)
                        TextButton(onClick = {
                            names = names - name
                            prefs.edit().putStringSet("names", names.toSet()).apply()
                        }) { Text("삭제") }
                    }
                }
            }
            Text("현재 저장소에는 기본 화면만 포함되어 있습니다. 백그라운드 감시·알림 기능은 다음 구현 단계에서 추가하고 기기 테스트가 필요합니다.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
