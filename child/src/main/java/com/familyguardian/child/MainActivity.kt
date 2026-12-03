package com.familyguardian.child

import android.app.Activity
import android.os.Bundle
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

class MainActivity:Activity(){private val io=Executors.newSingleThreadExecutor();private lateinit var code:EditText;private lateinit var status:TextView;private val base get()=BuildConfig.API_BASE_URL.trimEnd('/')
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);val box=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER_HORIZONTAL;setPadding(32,42,32,32)};box.addView(TextView(this).apply{text="أمان العائلة\nربط هاتف الطفل";textSize=25f;gravity=Gravity.CENTER});box.addView(TextView(this).apply{text="أدخل رمز الربط الذي أنشأه ولي الأمر. الرمز صالح لعشر دقائق ولمرة واحدة.";textSize=15f;setPadding(0,22,0,16)});code=EditText(this).apply{hint="رمز الربط";gravity=Gravity.CENTER;isSingleLine=true};box.addView(code);box.addView(Button(this).apply{text="ربط الجهاز";setOnClickListener{pair()}});status=TextView(this).apply{textSize=15f;setPadding(0,22,0,0)};box.addView(status);status.text="يجب ضبط عنوان خادم HTTPS قبل الربط.";setContentView(ScrollView(this).apply{addView(box)})}
 private fun pair(){val c=code.text.toString().trim().uppercase();if(c.length!=10||base.contains("example.invalid")){status.text="أدخل رمزًا صحيحًا وتأكد من إعداد خادم HTTPS.";return};status.text="جارٍ ربط الجهاز…";io.execute{try{val key=deviceKey();val data=JSONObject().put("pairingCode",c).put("deviceName",android.os.Build.MODEL.take(80)).put("platform","android").put("deviceKey",key);val conn=(URL(base+"/devices/pair").openConnection() as HttpURLConnection);conn.requestMethod="POST";conn.connectTimeout=12000;conn.readTimeout=15000;conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json");conn.outputStream.use{it.write(data.toString().toByteArray())};val codeHttp=conn.responseCode;val raw=(if(codeHttp in 200..299)conn.inputStream else conn.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty();val json=try{JSONObject(raw)}catch(_:Exception){JSONObject()};conn.disconnect();runOnUiThread{status.text=if(codeHttp in 200..299)"تم ربط الجهاز بنجاح. يمكنك الآن تفعيل إحصاءات الاستخدام من إعدادات Android." else json.optString("error","فشل الربط")}}catch(e:Exception){runOnUiThread{status.text="تعذر الاتصال بالخادم: ${e.message?:"network"}"}}}}
 private fun deviceKey():String{val p=getSharedPreferences("device_identity",0);val alias="fg_device_key_v1";val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};val secret:SecretKey=if(ks.containsAlias(alias))ks.getKey(alias,null) as SecretKey else KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()};val enc=p.getString("enc",null);val iv=p.getString("iv",null);val cipher=Cipher.getInstance("AES/GCM/NoPadding");if(enc!=null&&iv!=null){cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));return String(cipher.doFinal(Base64.decode(enc,Base64.NO_WRAP)))};val value=ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it)};cipher.init(Cipher.ENCRYPT_MODE,secret);val encrypted=cipher.doFinal(value.toByteArray());p.edit().putString("enc",Base64.encodeToString(encrypted,Base64.NO_WRAP)).putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).apply();return value}
}
