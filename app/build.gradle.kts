plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "com.oguripet"; compileSdk = 35; ndkVersion = "27.0.12077973"
  defaultConfig {
    applicationId = "com.oguripet"; minSdk = 31; targetSdk = 35; versionCode = 1; versionName = "1.0"
    ndk { abiFilters += "arm64-v8a" }
    externalNativeBuild { cmake { arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_shared", "-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod",
      "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384") } }
  }
  externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
  androidResources { noCompress += "gguf" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.google.mlkit:text-recognition:16.0.1") }
