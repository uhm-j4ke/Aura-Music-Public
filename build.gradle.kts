buildscript { repositories { google(); mavenCentral() }; dependencies { classpath("com.android.tools:r8:9.5.32") } }
plugins {
 id("com.android.library") version "8.13.2" apply false
 id("com.android.application") version "8.13.2" apply false
 kotlin("android") version "2.4.21" apply false
 kotlin("jvm") version "2.4.21" apply false
 kotlin("plugin.serialization") version "2.4.21" apply false
 id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
 id("app.cash.paparazzi") version "2.0.0-alpha04" apply false
 id("com.google.devtools.ksp") version "2.3.12" apply false
}
allprojects { configurations.configureEach { resolutionStrategy.eachDependency { if(requested.group == "com.squareup.okhttp3") useVersion("5.1.0") } } }
