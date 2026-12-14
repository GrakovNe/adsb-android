plugins {
	alias(libs.plugins.android.application) apply false
	alias(libs.plugins.kotlin.compose) apply false
	alias(libs.plugins.kotlin.serialization) apply false
	alias(libs.plugins.hilt.android) apply false
	id("com.google.devtools.ksp") version "2.3.15" apply false
}