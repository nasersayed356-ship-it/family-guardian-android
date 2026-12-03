package com.familyguardian.parent

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class MainActivity : Activity() {
 private val io=Executors.newSingleThreadExecutor(); private val prefs by lazy { getSharedPreferences("parent",0) }
 private val tokenAlias = "family_guardian_parent_session_v1"
 private lateinit var status:TextView; private lateinit var email:EditText; private lateinit var password:EditText; private var familyId:String?=null; private var requestInFlight=false
 private val base:String get()=BuildConfig.API_BASE_URL.trimEnd('/')
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);if(!getSessionToken().isNullOrBlank()){val box=shell("أمان العائلة\nجارٍ استعادة جلسة ولي الأمر…");status.text="جارٍ التحقق من جلسة الدخول…";setContentView(ScrollView(this).apply{addView(box)});loadFamily()}else renderAuth()}
 private fun sessionKey():SecretKey {
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  val existing=store.getKey(tokenAlias,null) as? SecretKey
  if(existing!=null)return existing
  val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
  generator.init(KeyGenParameterSpec.Builder(tokenAlias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
   .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
   .setRandomizedEncryptionRequired(true)
   .build())
  return generator.generateKey()
 }
 private fun saveSessionToken(token:String):Boolean {
  if(token.isBlank())return false
  return try {
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.ENCRYPT_MODE,sessionKey())
   val encrypted=cipher.doFinal(token.toByteArray(Charsets.UTF_8))
   val payload=Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+"."+Base64.encodeToString(encrypted,Base64.NO_WRAP)
   prefs.edit().putString("token_encrypted",payload).remove("token").commit()
  } catch(_:Exception) { false }
 }
 private fun getSessionToken():String? {
  val encrypted=prefs.getString("token_encrypted",null)
  if(!encrypted.isNullOrBlank()) {
   return try {
    val parts=encrypted.split(".",limit=2)
    if(parts.size!=2)throw IllegalStateException("Invalid encrypted session")
    val iv=Base64.decode(parts[0],Base64.NO_WRAP)
    val data=Base64.decode(parts[1],Base64.NO_WRAP)
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE,sessionKey(),GCMParameterSpec(128,iv))
    String(cipher.doFinal(data),Charsets.UTF_8)
   } catch(_:Exception) { clearSessionToken();null }
  }
  // Migrate a legacy plaintext token once, then remove the old preference.
  val legacy=prefs.getString("token",null)
  if(!legacy.isNullOrBlank()) {
   if(saveSessionToken(legacy)) return legacy
   // Never retain the legacy plaintext token if secure migration fails.
   clearSessionToken()
   return null
  }
  return null
 }
 private fun clearSessionToken(){prefs.edit().remove("token").remove("token_encrypted").apply();try{KeyStore.getInstance("AndroidKeyStore").apply{load(null);if(containsAlias(tokenAlias))deleteEntry(tokenAlias)}}catch(_:Exception){}}
 private fun shell(title:String):LinearLayout { val box=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER_HORIZONTAL;setPadding(32,40,32,32)}; box.addView(TextView(this).apply{text=title;textSize=25f;gravity=Gravity.CENTER}); status=TextView(this).apply{textSize=15f;setPadding(0,20,0,20)};box.addView(status);return box }
 private fun renderAuth(){val box=shell("أمان العائلة\nتطبيق ولي الأمر");email=EditText(this).apply{hint="البريد الإلكتروني";inputType=33};password=EditText(this).apply{hint="كلمة المرور (12 حرفًا على الأقل)";inputType=129};box.addView(email);box.addView(password);box.addView(Button(this).apply{text="إنشاء حساب";setOnClickListener{auth(true)}});box.addView(Button(this).apply{text="تسجيل الدخول";setOnClickListener{auth(false)}});status.text="اضبط عنوان API_BASE_URL إلى خادم HTTPS قبل الاستخدام.";setContentView(ScrollView(this).apply{addView(box)}) }
 private fun auth(register:Boolean){val mail=email.text.toString().trim();val pass=password.text.toString();if(!mail.contains("@")||pass.length<12){status.text="أدخل بريدًا صحيحًا وكلمة مرور لا تقل عن 12 حرفًا.";return};request(if(register)"/auth/register" else "/auth/login","POST",JSONObject().put("email",mail).put("password",pass),false){ok,j->if(ok){if(!saveSessionToken(j.optString("accessToken"))){status.text="تعذر حفظ جلسة الدخول بأمان على هذا الجهاز.";return@request};loadFamily()}else status.text=j.optString("error","تعذر تسجيل الدخول")}}
 private fun loadFamily(){request("/me/families","GET",null,true){ok,j->if(ok){val a=j.optJSONArray("families");if(a!=null&&a.length()>0){familyId=a.getJSONObject(0).optString("id");dashboard()}else status.text="لا توجد أسرة لهذا الحساب."}else if(j.optString("error").contains("جلسة")||j.optString("error").contains("تسجيل الدخول")){clearSessionToken();renderAuth()}else status.text=j.optString("error","تعذر تحميل الأسرة")}}
 private fun dashboard(){val box=shell("أمان العائلة\nإدارة أجهزة الأسرة");status.text="تم تسجيل الدخول. أنشئ رمزًا مؤقتًا لهاتف الطفل.";box.addView(TextView(this).apply{text="من شاشة الأجهزة يمكنك مراجعة آخر اتصال مسجل لكل جهاز وإدارة إعداداته. الحالة مبنية على وقت آخر مزامنة وليست اتصالًا مباشرًا.";textSize=14f;setPadding(0,8,0,16)});box.addView(Button(this).apply{text="إنشاء رمز ربط للطفل";setOnClickListener{val id=familyId?:return@setOnClickListener;request("/families/$id/pairing-tokens","POST",JSONObject(),true){ok,j->status.text=if(ok)"رمز الربط: ${j.optString("pairingCode")}\nصالح لعشر دقائق ولمرة واحدة." else j.optString("error","تعذر إنشاء الرمز")}}});box.addView(Button(this).apply{text="عرض الأجهزة وحالة آخر اتصال";setOnClickListener{manageDevices()}});box.addView(Button(this).apply{text="تسجيل الخروج";setOnClickListener{clearSessionToken();prefs.edit().clear().apply();familyId=null;renderAuth()}});setContentView(ScrollView(this).apply{addView(box)})}
 private fun request(path:String,method:String,body:JSONObject?,auth:Boolean,done:(Boolean,JSONObject)->Unit){
  if(!base.startsWith("https://")||base.contains("example.invalid")){
   status.text="يجب ضبط عنوان خادم HTTPS حقيقي وإعادة بناء التطبيق قبل الاستخدام."
   return
  }
  if(requestInFlight){
   status.text="جارٍ تنفيذ طلب آخر، انتظر اكتماله ثم حاول مجددًا."
   return
  }
  requestInFlight=true
  status.text="جارٍ الاتصال بالخادم…"
  io.execute{
   var result=JSONObject()
   var success=false
   var connection:HttpURLConnection?=null
   try{
    connection=(URL(base+path).openConnection() as HttpURLConnection).apply{
     requestMethod=method
     connectTimeout=12000
     readTimeout=15000
     setRequestProperty("Accept","application/json")
     if(auth)getSessionToken()?.let{setRequestProperty("Authorization","Bearer $it")}
     if(body!=null){
      doOutput=true
      setRequestProperty("Content-Type","application/json")
      outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
     }
    }
    val code=connection.responseCode
    val stream=if(code in 200..299)connection.inputStream else connection.errorStream
    val raw=stream?.bufferedReader()?.use{it.readText()}.orEmpty()
    result=try{JSONObject(raw)}catch(_:Exception){JSONObject()}
    success=code in 200..299
   }catch(_:Exception){
    result=JSONObject().put("error","تعذر الاتصال بالخادم. تحقق من الإنترنت وحاول مرة أخرى.")
   }finally{
    connection?.disconnect()
   }
   runOnUiThread{
    requestInFlight=false
    done(success,result)
   }
  }
 }
 private fun connectionSummary(raw:String?):String { if(raw.isNullOrBlank()||raw=="null")return "لم يتصل بعد";return try { val instant=Instant.parse(raw);val minutes=Duration.between(instant,Instant.now()).toMinutes().coerceAtLeast(0);val elapsed=when { minutes<1 -> "منذ أقل من دقيقة";minutes<60 -> "منذ $minutes دقيقة";minutes<1440 -> "منذ ${minutes/60} ساعة";else -> "منذ ${minutes/1440} يوم" };val absolute=DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm").withZone(ZoneId.systemDefault()).format(instant);"$elapsed • $absolute" } catch (_:Exception) { "آخر اتصال مسجل: $raw" } }
 private fun manageDevices(){val id=familyId?:return;request("/families/$id/devices","GET",null,true){ok,j->if(!ok){status.text=j.optString("error","تعذر تحميل الأجهزة");return@request};val a=j.optJSONArray("devices");if(a==null||a.length()==0){status.text="لا توجد أجهزة مرتبطة حتى الآن.";return@request};val rows=(0 until a.length()).map{a.getJSONObject(it)};val labels=rows.map{it.optString("device_name")+" • "+connectionSummary(it.optString("last_seen_at").takeIf{value->!it.isNull("last_seen_at")})}.toTypedArray();android.app.AlertDialog.Builder(this).setTitle("أجهزة الأسرة").setItems(labels){_,which->deviceActions(id,rows[which].optString("id"),rows[which].optString("device_name"))}.setNegativeButton("إغلاق",null).show()}}
 private fun deviceActions(family:String,device:String,name:String){val items=arrayOf("ضبط الحد اليومي","عرض تقارير الاستخدام","إلغاء ربط الجهاز");android.app.AlertDialog.Builder(this).setTitle(name).setItems(items){_,which->when(which){0->editDailyLimit(family,device);1->showUsage(family,device);2->android.app.AlertDialog.Builder(this).setMessage("سيُلغى ربط هذا الجهاز ولن يتمكن من إرسال تقارير جديدة.").setNegativeButton("تراجع",null).setPositiveButton("إلغاء الربط"){_,_->request("/families/$family/devices/$device","DELETE",null,true){ok,_->status.text=if(ok)"تم إلغاء ربط الجهاز." else "تعذر إلغاء الربط."}}.show()}}.show()}
 private fun editDailyLimit(family:String,device:String){request("/families/$family/devices/$device/policy","GET",null,true){ok,j->if(!ok){status.text=j.optString("error","تعذر تحميل السياسة");return@request};val p=j.optJSONObject("policy")?:JSONObject();val limitInput=EditText(this).apply{inputType=2;hint="الحد اليومي بالدقائق";setText(p.optInt("daily_limit_minutes",120).toString())};val quietStartInput=EditText(this).apply{hint="بداية فترة الهدوء (HH:MM)";setText(p.optString("quiet_start").takeIf{it.isNotBlank()&&it!="null"}?.take(5).orEmpty())};val quietEndInput=EditText(this).apply{hint="نهاية فترة الهدوء (HH:MM)";setText(p.optString("quiet_end").takeIf{it.isNotBlank()&&it!="null"}?.take(5).orEmpty())};val blockedPackagesInput=EditText(this).apply{hint="مثال: com.example.app";minLines=3;maxLines=6;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE;val saved=p.optJSONArray("blocked_packages");setText(if(saved==null)"" else (0 until saved.length()).joinToString("\n"){saved.optString(it)})};val form=LinearLayout(this).apply{orientation=1;setPadding(32,12,32,0);addView(TextView(this@MainActivity).apply{text="الحد اليومي وفترة الهدوء (حسب توقيت الهاتف). اجعل الحد 0 لتعطيل تنبيه الحد اليومي. فترة الهدوء تؤجل التنبيه فقط ولا تمنع استخدام التطبيقات.";textSize=14f});addView(limitInput);addView(quietStartInput);addView(quietEndInput);addView(TextView(this@MainActivity).apply{text="قائمة التطبيقات (اسم الحزمة لكل سطر). تُحفظ للإعداد فقط؛ الحظر الفعلي لم يُنفّذ بعد.";textSize=13f});addView(blockedPackagesInput)};android.app.AlertDialog.Builder(this).setTitle("إعدادات وقت الاستخدام").setView(form).setNegativeButton("إلغاء",null).setPositiveButton("حفظ"){_,_->val n=limitInput.text.toString().toIntOrNull();if(n==null||n !in 0..1440){status.text="أدخل حدًا يوميًا من 0 إلى 1440 دقيقة.";return@setPositiveButton};val qs=quietStartInput.text.toString().trim();val qe=quietEndInput.text.toString().trim();val validTime=Regex("^([01]\\d|2[0-3]):[0-5]\\d$");if((qs.isEmpty())!=(qe.isEmpty())||(qs.isNotEmpty()&&(!validTime.matches(qs)||!validTime.matches(qe)||qs==qe))){status.text="أدخل وقتي بداية ونهاية مختلفين بصيغة HH:MM، أو اتركهما فارغين لتعطيل فترة الهدوء.";return@setPositiveButton};val packages=blockedPackagesInput.text.toString().lines().map{it.trim()}.filter{it.isNotEmpty()}.distinct();val packagePattern=Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$");if(packages.size>100||packages.any{!packagePattern.matches(it)}){status.text="راجع أسماء الحزم: استخدم اسمًا صحيحًا مثل com.example.app، بحد أقصى 100 تطبيق.";return@setPositiveButton};val packageArray=org.json.JSONArray();packages.forEach{packageArray.put(it)};val body=JSONObject().put("dailyLimitMinutes",n).put("quietStart",if(qs.isEmpty())JSONObject.NULL else qs).put("quietEnd",if(qe.isEmpty())JSONObject.NULL else qe).put("blockedPackages",packageArray);request("/families/$family/devices/$device/policy","PUT",body,true){saved,_->status.text=if(saved)"حُفظ الحد اليومي وفترة الهدوء وقائمة التطبيقات على الخادم. الحظر الفعلي لم يُفعّل بعد." else "تعذر حفظ الإعدادات."}}.show()}}
 private fun showUsage(family:String,device:String){request("/families/$family/devices/$device/usage","GET",null,true){ok,j->if(!ok){status.text=j.optString("error","تعذر تحميل التقارير");return@request};val a=j.optJSONArray("reports");val lines=(0 until (a?.length()?:0)).map{val x=a!!.getJSONObject(it);val updated=try{val instant=Instant.parse(x.optString("updated_at"));DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(instant)}catch(_:Exception){"وقت غير متاح"};x.optString("report_date") + ": " + x.optInt("total_minutes") + " دقيقة (تقديري) • آخر تحديث " + updated};android.app.AlertDialog.Builder(this).setTitle("تقارير الاستخدام — آخر 30 يومًا").setMessage("الأرقام تقديرية وليست مراقبة مباشرة. وقت التحديث معروض بتوقيت الهاتف. قد تتأخر التقارير بسبب قيود Android أو انقطاع الإنترنت.\n\n"+if(lines.isEmpty())"لا توجد تقارير استخدام بعد. تأكد من ربط جهاز الطفل وتفعيل إذن إحصاءات الاستخدام والمزامنة الاختيارية لديه." else lines.joinToString("\n")).setPositiveButton("حسنًا",null).show()}}

}
