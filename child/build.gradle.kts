plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
 dependencies {\n    implementation("androidx.work:work-runtime-ktx:2.10.0")\n    testImplementation("junit:junit:4.13.2")\n}
val apiBaseUrl = providers.gradleProperty("API_BASE_URL").orElse("https://example.invalid").get()
android {
 namespace = "com.familyguardian.child"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.familyguardian.child"
  minSdk = 26
  targetSdk = 35
  versionCode = 2
  versionName = "0.2.0"
  buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
 }
 buildFeatures { buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
