plugins {
  // AGP is already on the classpath via :app; only the id, not a version.
  id("com.android.test")
}

android {
  namespace = "org.grakovne.adsb.acceptancetest"
  compileSdk = 37
  compileSdkMinor = 1
  targetProjectPath = ":app"
  experimentalProperties["android.experimental.self-instrumenting"] = true

  defaultConfig {
    minSdk = 28
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
  }

  buildTypes {
    // Mirrors the app's minified type so connectedMinifiedTest drives the R8 build.
    create("minified") {
      isDebuggable = false
      signingConfig = signingConfigs.getByName("debug")
    }
  }
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(25)
  }
}

dependencies {
  implementation(libs.androidx.test.ext.junit)
  implementation(libs.androidx.test.runner)
  implementation(libs.androidx.test.uiautomator)
  implementation(libs.androidx.test.uiautomator.shell)
}