package com.familyguardian.parent

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
 private val io=Executors.newSingleThreadExecutor(); private val prefs by lazy { getSharedPreferences("parent",0) }
 private lateinit var status:TextView; private lateinit var email:EditText; private lateinit var password:EditText; private var familyId:String?=null
 private val base:String get()=BuildConfig.API_BASE_URL.trimEnd('/')
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState); renderAuth()}
 private fun shell(title:String):LinearLayout { val box=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER_HORIZONTAL;setPadding(32,40,32,32)}; box.addView(TextView(this).apply{text=title;textSize=25f;gravity=Gravity.CENTER}); status=TextView(this).apply{textSize=15f;setPadding(0,20,0,20)};box.addView(status);return box }
 private fun renderAuth(){val box=shell("أمان العائلة\nتطبيق ولي الأمر");email=EditText(this).apply{hint="البريد الإلكتروني";inputType=33};password=EditText(this).apply{hint="كلمة المرور (12 حرفًا على الأقل)";inputType=129};box.addView(email);box.addView(password);box.addView(Button(this).apply{text="إنشاء حساب";setOnClickListener{auth(true)}});box.addView(Button(this).apply{text="تسجيل الدخول";setOnClickListener{auth(false)}});status.text="اضبط عنوان API_BASE_URL إلى خادم HTTPS قبل الاستخدام.";setContentView(ScrollView(this).apply{addView(box)}) }
 private fun auth(register:Boolean){val mail=email.text.toString().trim();val pass=password.text.toString();if(!mail.contains("@")||pass.length<12){status.text="أدخل بريدًا صحيحًا وكلمة مرور لا تقل عن 12 حرفًا.";return};request(if(register)"/auth/register" else "/auth/login","POST",JSONObject().put("email",mail).put("password",pass),false){ok,j->if(ok){prefs.edit().putString("token",j.optString("accessToken")).apply();loadFamily()}else status.text=j.optString("error","تعذر تسجيل الدخول")}}
 private fun loadFamily(){request("/me/families","GET",null,true){ok,j->if(ok){val a=j.optJSONArray("families");if(a!=null&&a.length()>0){familyId=a.getJSONObject(0).optString("id");dashboard()}else status.text="لا توجد أسرة لهذا الحساب."}else status.text=j.optString("error","تعذر تحميل الأسرة")}}
 private fun dashboard(){val box=shell("أمان العائلة\nإدارة أجهزة الأسرة");status.text="تم تسجيل الدخول. أنشئ رمزًا مؤقتًا لهاتف الطفل.";box.addView(Button(this).apply{text="إنشاء رمز ربط للطفل";setOnClickListener{val id=familyId?:return@setOnClickListener;request("/families/$id/pairing-tokens","POST",JSONObject(),true){ok,j->status.text=if(ok)"رمز الربط: ${j.optString("pairingCode")}\nصالح لعشر دقائق ولمرة واحدة." else j.optString("error","تعذر إنشاء الرمز")}}});box.addView(Button(this).apply{text="تحديث الأجهزة";setOnClickListener{val id=familyId?:return@setOnClickListener;request("/families/$id/devices","GET",null,true){ok,j->val a=j.optJSONArray("devices");status.text=if(ok)"الأجهزة المرتبطة: ${a?.length()?:0}" else j.optString("error")}}});box.addView(Button(this).apply{text="إدارة الأجهزة والرقابة";setOnClickListener{manageDevices()}});box.addView(Button(this).apply{text="تسجيل الخروج";setOnClickListener{prefs.edit().clear().apply();renderAuth()}});setContentView(ScrollView(this).apply{addView(box)})}
 private fun request(path:String,method:String,body:JSONObject?,auth:Boolean,done:(Boolean,JSONObject)->Unit){if(base.contains("example.invalid")){status.text="عنوان الخادم غير مضبوط. أعد البناء باستخدام API_BASE_URL حقيقي.";return};status.text="جارٍ الاتصال بالخادم…";io.execute{var result=JSONObject();var success=false;try{val c=(URL(base+path).openConnection() as HttpURLConnection);c.requestMethod=method;c.connectTimeout=12000;c.readTimeout=15000;c.setRequestProperty("Accept","application/json");if(auth)prefs.getString("token",null)?.let{c.setRequestProperty("Authorization","Bearer $it")};if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray())}};val code=c.responseCode;val stream=if(code in 200..299)c.inputStream else c.errorStream;val raw=stream?.bufferedReader()?.use{it.readText()}.orEmpty();result=try{JSONObject(raw)}catch(_:Exception){JSONObject()};success=code in 200..299;c.disconnect()}catch(e:Exception){result=JSONObject().put("error","تعذر الاتصال بالخادم: ${e.message?:"network"}")};runOnUiThread{done(success,result)}}}
}
