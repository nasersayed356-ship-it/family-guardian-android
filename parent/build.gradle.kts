plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
 namespace = "com.familyguardian.parent"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.familyguardian.parent"
  minSdk = 26
  targetSdk = 35
  versionCode = 1
  versionName = "0.1.0"
  buildConfigField("String", "API_BASE_URL", "\"https://example.invalid\"")
 }
 buildFeatures { buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
