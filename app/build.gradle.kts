plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.hilt.android)
  id("com.google.devtools.ksp")
  id("org.jmailen.kotlinter") version "5.7.1"
  id("jacoco")
}

android {
  namespace = "org.grakovne.adsb"
  compileSdk = 37
  // Compose 1.13.1 (composeBom 2026.12.00) requires compileSdk 37.1 or later.
  compileSdkMinor = 1

  // Bundle the exported Room schemas into the androidTest APK so MigrationTestHelper can load them.
  sourceSets {
    getByName("androidTest") {
      assets.srcDirs(files("$projectDir/schemas"))
    }
  }

  defaultConfig {
    applicationId = "org.grakovne.adsb"
    minSdk = 28
    targetSdk = 37
    versionCode = 1
    versionName = "0.1.0"

    testInstrumentationRunner = "org.grakovne.adsb.HiltTestRunner"
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    // R8-minified debuggable-ish build for the acceptance suite (mirror of lissen's minified type).
    create("minified") {
      initWith(getByName("release"))
      applicationIdSuffix = ".minified"
      versionNameSuffix = " (MINIFIED TEST)"
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks.add("release")
      isMinifyEnabled = true
      isShrinkResources = true
    }

    debug {
      applicationIdSuffix = ".debug"
      versionNameSuffix = " (DEBUG)"
      isDebuggable = true
      matchingFallbacks.add("release")
    }
  }

  // MapLibre ships native libs per ABI; a universal APK carries all of them
  // (~46 MB). One APK per ABI keeps each install small.
  splits {
    abi {
      isEnable = true
      reset()
      include("arm64-v8a", "armeabi-v7a", "x86_64")
      isUniversalApk = false
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  buildToolsVersion = "37.0.0"

  lint {
    disable.add("MissingTranslation")
  }

  testOptions {
    unitTests.all {
      it.useJUnitPlatform()
      it.maxParallelForks = 4
    }
  }
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(25)
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

configurations.all {
  // Hilt runs through javac with its own shaded kotlin-metadata-jvm, which chokes on
  // Kotlin 2.5 class metadata; force the matching metadata library (same fix as lissen).
  resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:2.5.0")
}

kotlinter {
  reporters = arrayOf("checkstyle", "plain")
  ignoreFormatFailures = false
  ignoreLintFailures = false
}

tasks.named("check") {
  dependsOn("lintKotlin")
}

jacoco {
  toolVersion = "0.8.13"
}

tasks.register<JacocoReport>("jacocoTestReport") {
  dependsOn("testDebugUnitTest")
  reports {
    xml.required = true
    html.required = true
  }
  // AGP 9 built-in Kotlin writes classes here, not tmp/kotlin-classes.
  val debugTree =
    fileTree("${layout.buildDirectory.get()}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")
  val mainSrc = "$projectDir/src/main/kotlin"
  sourceDirectories.setFrom(files(mainSrc))
  classDirectories.setFrom(debugTree)
  executionData.setFrom(fileTree(layout.buildDirectory).include("jacoco/testDebugUnitTest.exec"))
}

dependencies {
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.service)
  implementation(libs.androidx.hilt.navigation.compose)

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.ui.tooling)
  implementation(libs.androidx.ui.tooling.preview)

  implementation(libs.hilt.android)
  ksp(libs.hilt.android.compiler)

  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  implementation(libs.maplibre.android)

  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.timber)

  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockk)
  testImplementation(libs.kotlinx.coroutines.test)
  testRuntimeOnly(libs.junit.platform.launcher)

  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.rules)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  androidTestImplementation(libs.hilt.android.testing)
  androidTestImplementation(libs.mockk.android)
  androidTestImplementation(libs.androidx.room.testing)
  debugImplementation(libs.androidx.ui.test.manifest)
  kspAndroidTest(libs.hilt.android.compiler)
}