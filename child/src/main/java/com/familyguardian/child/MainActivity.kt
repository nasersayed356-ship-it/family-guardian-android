package com.familyguardian.child

import android.app.Activity
import android.os.Bundle
import android.app.AppOpsManager
import android.os.Process
import android.provider.Settings
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import android.view.Gravity
import android.widget.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MainActivity:Activity(){private val io=Executors.newSingleThreadExecutor();private lateinit var code:EditText;private lateinit var status:TextView;private lateinit var pairButton:Button;private var pairInFlight=false;@Volatile private var verifyInFlight=false;private val base get()=BuildConfig.API_BASE_URL.trimEnd('/')
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);val paired=getSharedPreferences("device_identity",0).getBoolean("paired",false);val box=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER_HORIZONTAL;setPadding(32,42,32,32)};box.addView(TextView(this).apply{text="أمان العائلة\nربط هاتف الطفل";textSize=25f;gravity=Gravity.CENTER});box.addView(TextView(this).apply{text="يتم الربط برمز مؤقت ينشئه ولي الأمر. الرمز صالح لعشر دقائق ولمرة واحدة.";textSize=15f;setPadding(0,22,0,16)});code=EditText(this).apply{hint="رمز الربط";gravity=Gravity.CENTER;isSingleLine=true;isEnabled=!paired};box.addView(code);pairButton=Button(this).apply{text=if(paired)"الجهاز مرتبط بالفعل" else "ربط الجهاز";isEnabled=!paired;setOnClickListener{pair()}};box.addView(pairButton);box.addView(TextView(this).apply{text="المزامنة اختيارية ولا تبدأ إلا بعد ربط الجهاز ومنح إذن إحصاءات الاستخدام. تُرسل إجمالي دقائق الاستخدام فقط، ولا تُرسل أسماء التطبيقات أو محتواها. تعمل المزامنة دوريًا كل 15 دقيقة على الأقل، وقد يؤخر Android تنفيذها لتوفير البطارية.";textSize=14f;setPadding(0,18,0,8)});box.addView(Button(this).apply{text="فتح إعداد إذن إحصاءات الاستخدام";setOnClickListener{if(!getSharedPreferences("device_identity",0).getBoolean("paired",false)){status.text="اربط الجهاز أولًا باستخدام رمز ولي الأمر.";return@setOnClickListener};startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))}});box.addView(Button(this).apply{text="بدء مزامنة تقارير الاستخدام";setOnClickListener{if(!getSharedPreferences("device_identity",0).getBoolean("paired",false)){status.text="اربط الجهاز برمز ولي الأمر أولًا، ثم يمكنك تفعيل المزامنة.";return@setOnClickListener};if(hasUsageAccess())scheduleSync() else {status.text="امنح إذن إحصاءات الاستخدام من إعدادات Android، ثم ارجع واضغط بدء المزامنة.";startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))}}});box.addView(Button(this).apply{text="إيقاف مزامنة تقارير الاستخدام";setOnClickListener{getSharedPreferences("device_identity",0).edit().putBoolean("usage_sync_enabled",false).apply();WorkManager.getInstance(this@MainActivity).cancelUniqueWork("family_guardian_usage_sync");status.text="تم إيقاف المزامنة. لن تعود تلقائيًا عند فتح التطبيق."}});status=TextView(this).apply{textSize=15f;setPadding(0,22,0,0)};box.addView(status);status.text=if(!base.startsWith("https://")||base.contains("example.invalid"))"عنوان خادم HTTPS غير مضبوط في نسخة التطبيق. لا يمكن الربط قبل ضبطه وإعادة البناء." else if(paired)"هذا الجهاز مرتبط بالفعل. يمكنك تفعيل أو إيقاف مزامنة إجمالي الاستخدام من هنا." else "ابدأ بربط الجهاز باستخدام الرمز الذي ينشئه ولي الأمر.";setContentView(ScrollView(this).apply{addView(box)})}
 private fun pair(){
  if(getSharedPreferences("device_identity",0).getBoolean("paired",false)){
   status.text="هذا الجهاز مرتبط بالفعل. لا تحتاج إلى إنشاء ربط جديد."
   return
  }
  if(pairInFlight){
   status.text="جارٍ تنفيذ طلب الربط، انتظر اكتماله."
   return
  }
  val pairingCode=code.text.toString().trim().uppercase()
  if(pairingCode.length!=10||!base.startsWith("https://")||base.contains("example.invalid")){
   status.text="أدخل رمزًا صحيحًا وتأكد من إعداد عنوان خادم HTTPS صالح."
   return
  }
  pairInFlight=true
  pairButton.isEnabled=false
  status.text="جارٍ ربط الجهاز…"
  io.execute{
   var connection:HttpURLConnection?=null
   var httpStatus=0
   var response=JSONObject()
   try{
    val key=deviceKey()
    val body=JSONObject().put("pairingCode",pairingCode)
     .put("deviceName",android.os.Build.MODEL.take(80))
     .put("platform","android").put("deviceKey",key)
    connection=(URL(base+"/devices/pair").openConnection() as HttpURLConnection).apply{
     requestMethod="POST"
     connectTimeout=12000
     readTimeout=15000
     doOutput=true
     setRequestProperty("Accept","application/json")
     setRequestProperty("Content-Type","application/json")
    }
    connection.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
    httpStatus=connection.responseCode
    val raw=(if(httpStatus in 200..299)connection.inputStream else connection.errorStream)
     ?.bufferedReader()?.use{it.readText()}.orEmpty()
    response=try{JSONObject(raw)}catch(_:Exception){JSONObject()}
   }catch(_:Exception){
    response=JSONObject().put("error","تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مرة أخرى.")
   }finally{
    connection?.disconnect()
   }
   runOnUiThread{
    pairInFlight=false
    val paired=httpStatus in 200..299
    if(paired){
     getSharedPreferences("device_identity",0).edit().putBoolean("paired",true).apply()
     code.isEnabled=false
     pairButton.text="الجهاز مرتبط بالفعل"
    }else{
     pairButton.isEnabled=true
    }
    status.text=if(paired)
     "تم ربط الجهاز بنجاح. يمكنك الآن تفعيل مزامنة إجمالي الاستخدام اختياريًا."
     else response.optString("error","فشل الربط")
   }
  }
 }
 private fun deviceKey():String{val p=getSharedPreferences("device_identity",0);val alias="fg_device_key_v1";val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};val secret:SecretKey=if(ks.containsAlias(alias))ks.getKey(alias,null) as SecretKey else KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()};val enc=p.getString("enc",null);val iv=p.getString("iv",null);val cipher=Cipher.getInstance("AES/GCM/NoPadding");if(enc!=null&&iv!=null){cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));return String(cipher.doFinal(Base64.decode(enc,Base64.NO_WRAP)))};val value=ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it)};cipher.init(Cipher.ENCRYPT_MODE,secret);val encrypted=cipher.doFinal(value.toByteArray());p.edit().putString("enc",Base64.encodeToString(encrypted,Base64.NO_WRAP)).putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).apply();return value}
 override fun onResume(){
  super.onResume()
  val prefs=getSharedPreferences("device_identity",0)
  if(prefs.getBoolean("paired",false)){
   verifyPairingWithServer()
   if(prefs.getBoolean("usage_sync_enabled",false)&&hasUsageAccess())enqueueSync()
  }
 }
 private fun verifyPairingWithServer(){
  if(!base.startsWith("https://")||base.contains("example.invalid")){status.text="عنوان خادم HTTPS غير مضبوط. تعذر التحقق من حالة الربط.";return}
  if(verifyInFlight)return
  verifyInFlight=true
  io.execute {
   var connection:HttpURLConnection?=null
   var response=0
   try {
    val key=deviceKey()
    connection=(URL(base+"/devices/heartbeat").openConnection() as HttpURLConnection).apply{
     requestMethod="POST";connectTimeout=10000;readTimeout=10000
     setRequestProperty("Accept","application/json")
     setRequestProperty("X-Device-Key",key)
    }
    response=connection.responseCode
    (if(response in 200..299)connection.inputStream else connection.errorStream)?.close()
   } catch (_:Exception) {
    // A temporary network failure must not erase a valid local pairing.
   } finally {
    connection?.disconnect()
    verifyInFlight=false
   }
   if(response==401){
    val prefs=getSharedPreferences("device_identity",0)
    prefs.edit().putBoolean("paired",false).putBoolean("usage_sync_enabled",false).apply()
    WorkManager.getInstance(this).cancelUniqueWork("family_guardian_usage_sync")
    runOnUiThread {
     code.isEnabled=true
     pairButton.isEnabled=true
     pairButton.text="ربط الجهاز"
     status.text="ألغى ولي الأمر ربط هذا الجهاز. يمكنك إدخال رمز ربط جديد إذا رغبت في إعادة الربط."
    }
   }
  }
 }
 private fun hasUsageAccess():Boolean{val ops=getSystemService(APP_OPS_SERVICE) as AppOpsManager;return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),packageName)==AppOpsManager.MODE_ALLOWED}
 private fun scheduleSync(){val prefs=getSharedPreferences("device_identity",0);if(!prefs.getBoolean("paired",false)){status.text="اربط الجهاز برمز ولي الأمر أولًا، ثم يمكنك تفعيل المزامنة.";return};if(!hasUsageAccess()){status.text="يلزم تفعيل إذن إحصاءات الاستخدام من إعدادات Android قبل بدء المزامنة.";startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));return};prefs.edit().putBoolean("usage_sync_enabled",true).apply();if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),701);status.text="اختر السماح بالإشعارات لتلقي تنبيه الحد اليومي. ستعمل المزامنة حتى إذا رفضت الإشعارات.";return};enqueueSync()}
 override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==701&&getSharedPreferences("device_identity",0).getBoolean("usage_sync_enabled",false)){enqueueSync();if(grantResults.isEmpty()||grantResults[0]!=android.content.pm.PackageManager.PERMISSION_GRANTED)status.text="المزامنة مفعّلة، لكن تنبيهات الحد متوقفة لأن إذن الإشعارات غير ممنوح."}}
 private fun enqueueSync(){val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();val work=PeriodicWorkRequestBuilder<UsageSyncWorker>(15,TimeUnit.MINUTES).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build();WorkManager.getInstance(this).enqueueUniquePeriodicWork("family_guardian_usage_sync",ExistingPeriodicWorkPolicy.KEEP,work);status.text="مزامنة إجمالي الاستخدام مفعّلة دوريًا عند توفر الإنترنت. قد يؤخر Android التنفيذ لتوفير البطارية، ويمكنك إيقافها من داخل التطبيق."}

}
