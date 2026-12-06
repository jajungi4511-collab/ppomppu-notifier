package kr.co.ppomppu.notifier
import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.jsoup.Jsoup
import org.jsoup.HttpStatusException

class MonitorService : Service() {
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO); private var worker:Job?=null
 private val prefs by lazy { getSharedPreferences("targets",MODE_PRIVATE) }; private val monitorChannel="ppomppu_monitor_silent"; private val postChannel="ppomppu_post_alert"
 override fun onCreate(){
  super.onCreate()
  if(Build.VERSION.SDK_INT>=26){
   val manager=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
   manager.createNotificationChannel(NotificationChannel(monitorChannel,"모니터링 상태",NotificationManager.IMPORTANCE_LOW).apply{description="백그라운드 감시 상태 표시"})
   manager.createNotificationChannel(NotificationChannel(postChannel,"뽐뿌 새 글 알림",NotificationManager.IMPORTANCE_HIGH).apply{description="관심 닉네임의 새 게시글 알림"})
  }
 }
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  if(intent?.action==ACTION_STOP){prefs.edit().putBoolean("running",false).apply();worker?.cancel();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY}
  startForeground(1001,notification("증권포럼 확인 중"));prefs.edit().putBoolean("running",true).apply()
  if(worker?.isActive!=true)worker=scope.launch{monitor()};return START_STICKY
 }
 private fun cleanAuthor(raw:String):String{
  var value=raw.trim()
  // 모바일 목록은 [일반]닉네임 / [뉴스]닉네임 형태로 말머리와 작성자를 함께 표시한다.
  value=value.replace(Regex("^\\[[^\\]]+\\]\\s*"),"").trim()
  return value
 }
 private fun isTimeOrMetaLine(line:String):Boolean{
  val s=line.trim()
  return s.matches(Regex(".*(?:[01]?\\d|2[0-3]):[0-5]\\d.*")) ||
   s.matches(Regex("(?i).*(?:방금|\\d+분 전|\\d+시간 전|어제|오늘|조회\\s*\\d+|추천\\s*\\d+).*"))
 }
 private suspend fun monitor(){
  var backoff=0L;var baseline=prefs.getBoolean("baseline_ready",false)
  while(true){
   val names=prefs.getStringSet("names",emptySet())?.toSet().orEmpty()
   if(names.isEmpty())status("관심 닉네임을 등록해 주세요") else try{
    val pageCount=prefs.getInt("pages",3).let{if(it in listOf(1,3,5))it else 3}
    val posts=withContext(Dispatchers.IO){
     val allPosts=mutableListOf<Post>()
     for(page in 1..pageCount){
      if(page>1)delay(350)
      val doc=Jsoup.connect("$BOARD&page=$page")
      .userAgent("Mozilla/5.0 (Linux; Android 14; SM-S918N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
      .header("Accept","text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
      .header("Accept-Language","ko-KR,ko;q=0.9,en-US;q=0.8")
      .header("Referer","https://m.ppomppu.co.kr/")
      .timeout(20000).get()
     val pagePosts=doc.select("a[href*=bbs_view.php][href*=no=]").mapNotNull{a->
      val href=a.absUrl("href").ifBlank{a.attr("href")}
      val id=Regex("[?&]no=(\\d+)").find(href)?.groupValues?.get(1)?:return@mapNotNull null
      val title=a.text().trim()
      if(title.isBlank())return@mapNotNull null
      val ancestors=generateSequence(a.parent()){it.parent()}.take(7).toList()
      val container=ancestors.firstOrNull{it.select("a[href*=bbs_view.php][href*=no=]").size<=2 && it.text().length in title.length..500}?:a.parent()
      val named=container.select(".nick,.nickname,.name,.writer,.user,[class*=nick],[class*=writer],[class*=name]")
       .map{cleanAuthor(it.text())}.firstOrNull{it.isNotBlank()&&it!=title&&!isTimeOrMetaLine(it)}
      val lines=container.wholeText().lines().map{it.trim()}.filter{it.isNotBlank()}
      val titleIndex=lines.indexOfFirst{it.contains(title)}
      val below=if(titleIndex>=0)lines.drop(titleIndex+1).firstOrNull{it.isNotBlank()&&!isTimeOrMetaLine(it)} else null
      val author=cleanAuthor(named?:below.orEmpty())
      if(author.isBlank()||author==title||author.length>40)return@mapNotNull null
      Post(id,title,author,if(href.startsWith("http"))href else "https://m.ppomppu.co.kr"+href)
     }
      allPosts.addAll(pagePosts)
     }
     allPosts.distinctBy{it.id}
    }
    val authorSample=posts.take(4).joinToString(", "){it.author}
    if(!baseline){
     val seen=prefs.getStringSet("seen_ids",emptySet())?.toMutableSet()?:mutableSetOf()
     seen.addAll(posts.map{it.id})
     prefs.edit().putStringSet("seen_ids",seen.toList().takeLast(400).toSet()).putBoolean("baseline_ready",true).apply()
     baseline=true
     status("초기 목록 저장 · ${pageCount}페이지 ${posts.size}개 · 작성자: ${authorSample.ifBlank{"없음"}}")
    }else{
     val seen=prefs.getStringSet("seen_ids",emptySet())?.toMutableSet()?:mutableSetOf()
     // 파서 교체 후 현재 목록에 남아 있는 관심 작성자의 글은 한 번 재검사해 놓친 알림을 보완한다.
     val migrationDone=prefs.getBoolean("author_parser_v2",false)
     if(!migrationDone){
      posts.filter{it.author in names}.forEach{seen.remove(it.id)}
      prefs.edit().putBoolean("author_parser_v2",true).apply()
     }
     val fresh=posts.filter{it.id !in seen&&it.author in names}
     posts.forEach{seen.add(it.id)}
     prefs.edit().putStringSet("seen_ids",seen.toList().takeLast(400).toSet()).apply()
     fresh.asReversed().forEach{notifyPost(it)}
     status("${pageCount}페이지 ${posts.size}개 · 새 글 ${fresh.size}개 · 작성자: ${authorSample.ifBlank{"없음"}}")
    }
    backoff=0L
   }catch(e:CancellationException){throw e}
   catch(e:HttpStatusException){backoff=if(backoff==0L)60000L else (backoff*2).coerceAtMost(1800000L);status("뽐뿌 접속 응답 오류 HTTP "+e.statusCode+" · "+(backoff/60000)+"분 후 재시도")}
   catch(e:Exception){backoff=if(backoff==0L)60000L else (backoff*2).coerceAtMost(1800000L);status("읽기 오류 "+(e.message?:e.javaClass.simpleName).take(45)+" · "+(backoff/60000)+"분 후 재시도")}
   if(backoff>0)delay(backoff) else {
    val now=java.util.Calendar.getInstance()
    val hour=now.get(java.util.Calendar.HOUR_OF_DAY)
    val night=hour<6
    val selected=prefs.getInt(if(night)"night_interval" else "day_interval",if(night)120 else 5)
    val interval=selected.coerceIn(3,180)*60000L
    val boundary=now.clone() as java.util.Calendar
    if(night){boundary.set(java.util.Calendar.HOUR_OF_DAY,6);boundary.set(java.util.Calendar.MINUTE,0);boundary.set(java.util.Calendar.SECOND,0);boundary.set(java.util.Calendar.MILLISECOND,0)}
    else {boundary.add(java.util.Calendar.DAY_OF_YEAR,1);boundary.set(java.util.Calendar.HOUR_OF_DAY,0);boundary.set(java.util.Calendar.MINUTE,0);boundary.set(java.util.Calendar.SECOND,0);boundary.set(java.util.Calendar.MILLISECOND,0)}
    val untilBoundary=(boundary.timeInMillis-now.timeInMillis).coerceAtLeast(1000L)
    delay(minOf(interval,untilBoundary))
   }
  }
 }
 private fun notifyPost(p:Post){
  val pi=PendingIntent.getActivity(this,p.id.hashCode(),Intent(Intent.ACTION_VIEW,android.net.Uri.parse(p.url)),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(this,postChannel).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("["+p.author+"] 새 게시글").setContentText(p.title).setStyle(NotificationCompat.BigTextStyle().bigText(p.title)).setContentIntent(pi).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
  (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(p.id.hashCode(),n)
 }
 private fun notification(msg:String)=NotificationCompat.Builder(this,monitorChannel).setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("뽐뿌 증권포럼 모니터링").setContentText(msg).setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW).setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
 private fun status(msg:String){(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(1001,notification(msg))}
 override fun onDestroy(){worker?.cancel();scope.cancel();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
 data class Post(val id:String,val title:String,val author:String,val url:String)
 companion object{const val ACTION_STOP="kr.co.ppomppu.notifier.STOP";private const val BOARD="https://m.ppomppu.co.kr/new/bbs_list.php?id=stock"}
}