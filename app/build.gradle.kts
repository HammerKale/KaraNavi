import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.detekt)
}

val keystoreProps = Properties().apply {
  val f = rootProject.file("keystore.properties")
  if (f.isFile) {
    f.inputStream().use { load(it) }
  }
}

val releaseStoreFilePath = keystoreProps.getProperty("storeFile")
  ?: System.getenv("KARANAVI_KEYSTORE_PATH")
val releaseStoreFile = releaseStoreFilePath?.let { rootProject.file(it) }?.takeIf { it.isFile }
val releaseStorePassword = keystoreProps.getProperty("storePassword")
  ?: System.getenv("KARANAVI_KEYSTORE_PASSWORD")
val releaseKeyAlias = keystoreProps.getProperty("keyAlias")
  ?: System.getenv("KARANAVI_KEY_ALIAS")
val releaseKeyPassword = keystoreProps.getProperty("keyPassword")
  ?: System.getenv("KARANAVI_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile != null &&
  !releaseStorePassword.isNullOrBlank() &&
  !releaseKeyAlias.isNullOrBlank() &&
  !releaseKeyPassword.isNullOrBlank()

android {
  namespace = "com.karanavi.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.karanavi.app"
    minSdk = 24
    targetSdk = 35
    versionCode = 5
    versionName = "1.2.0-beta.1"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = releaseStoreFile
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    debug {
      applicationIdSuffix = ".debug"
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    create("devRelease") {
      initWith(getByName("release"))
      applicationIdSuffix = ".debug"
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += listOf("release")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "/META-INF/LICENSE*",
        "/META-INF/NOTICE*",
        "/META-INF/*.version",
        "DebugProbesKt.bin",
        "kotlin-tooling-metadata.json"
      )
    }
  }
}

composeCompiler {
  stabilityConfigurationFiles.add(
    layout.projectDirectory.file("compose_compiler_config.conf")
  )
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
  jvmToolchain(17)
}

detekt {
  buildUponDefaultConfig = true
  allRules = false
  ignoreFailures = true
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  baseline.set(rootProject.file("config/detekt/baseline.xml"))
  source.setFrom(files("src/main/java"))
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)

  // Room Database
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  // Coroutines, Network & Serialization
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.retrofit)
  implementation(libs.retrofit.kotlinx.serialization)
  implementation(libs.okhttp)
  implementation(libs.okhttp.logging)

  // Image & QR
  implementation(libs.coil.compose)
  implementation(libs.zxing.core)

  // Baseline Profile installation for faster cold start & smoother first scroll
  implementation(libs.androidx.profileinstaller)
}
