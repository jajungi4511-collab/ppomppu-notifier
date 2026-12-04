package kr.co.ppomppu.notifier
import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.jsoup.Jsoup
class MonitorService : Service() {
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO); private var worker:Job?=null
 private val prefs by lazy { getSharedPreferences("targets",MODE_PRIVATE) }; private val channel="ppomppu_monitor"
 override fun onCreate(){super.onCreate();if(Build.VERSION.SDK_INT>=26)(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(channel,"뽐뿌 새 글 알림",NotificationManager.IMPORTANCE_HIGH))}
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action==ACTION_STOP){prefs.edit().putBoolean("running",false).apply();worker?.cancel();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY}
  startForeground(1001,notification("증권포럼 확인 중"));prefs.edit().putBoolean("running",true).apply()
  if(worker?.isActive!=true)worker=scope.launch{monitor()};return START_STICKY
 }
 private suspend fun monitor(){
  var backoff=0L;var baseline=prefs.getBoolean("baseline_ready",false)
  while(isActive){
   val names=prefs.getStringSet("names",emptySet())?.toSet().orEmpty()
   if(names.isEmpty())status("관심 닉네임을 등록해 주세요") else try{
    val posts=withContext(Dispatchers.IO){
     val doc=Jsoup.connect(BOARD).userAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36").header("Accept-Language","ko-KR,ko;q=0.9").timeout(20000).get()
     doc.select("tr").mapNotNull{tr->
      val a=tr.select("a[href*=view.php][href*=no=]").firstOrNull()?:return@mapNotNull null
      val href=a.absUrl("href").ifBlank{a.attr("href")}
      val id=Regex("[?&]no=(\\d+)").find(href)?.groupValues?.get(1)?:return@mapNotNull null
      val td=tr.select("td");if(td.size<3)return@mapNotNull null
      val author=td[2].text().trim();val title=a.text().trim()
      if(author.isBlank()||title.isBlank())return@mapNotNull null
      Post(id,title,author,if(href.startsWith("http"))href else "https://www.ppomppu.co.kr"+href)
     }
    }
    if(posts.isNotEmpty()){
     val seen=prefs.getStringSet("seen_ids",emptySet())?.toMutableSet()?:mutableSetOf()
     if(!baseline){seen.addAll(posts.map{it.id});prefs.edit().putStringSet("seen_ids",seen.toList().takeLast(400).toSet()).putBoolean("baseline_ready",true).apply();baseline=true;status("초기 목록 저장 완료")}
     else{val fresh=posts.filter{it.id !in seen&&it.author in names};posts.forEach{seen.add(it.id)};prefs.edit().putStringSet("seen_ids",seen.toList().takeLast(400).toSet()).apply();fresh.asReversed().forEach{notifyPost(it)};status("정상 확인 · 새 글 "+fresh.size+"개")}
    }else status("게시글 목록을 읽지 못했습니다")
    backoff=0L
   }catch(e:CancellationException){throw e}catch(_:Exception){backoff=if(backoff==0L)60000L else (backoff*2).coerceAtMost(1800000L);status("접속 오류 · "+(backoff/60000)+"분 후 재시도")}
   delay(if(backoff>0)backoff else prefs.getInt("interval",5).coerceIn(3,30)*60000L)
  }
 }
 private fun notifyPost(p:Post){
  val pi=PendingIntent.getActivity(this,p.id.hashCode(),Intent(Intent.ACTION_VIEW,android.net.Uri.parse(p.url)),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(this,channel).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("["+p.author+"] 새 게시글").setContentText(p.title).setStyle(NotificationCompat.BigTextStyle().bigText(p.title)).setContentIntent(pi).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
  (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(p.id.hashCode(),n)
 }
 private fun notification(msg:String)=NotificationCompat.Builder(this,channel).setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("뽐뿌 증권포럼 모니터링").setContentText(msg).setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW).setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
 private fun status(msg:String){(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(1001,notification(msg))}
 override fun onDestroy(){worker?.cancel();scope.cancel();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
 data class Post(val id:String,val title:String,val author:String,val url:String)
 companion object{const val ACTION_STOP="kr.co.ppomppu.notifier.STOP";private const val BOARD="https://www.ppomppu.co.kr/zboard/zboard.php?id=stock"}
}