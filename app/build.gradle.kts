plugins { id("app.cash.paparazzi"); id("com.android.application"); kotlin("android"); kotlin("plugin.serialization"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
android {
 namespace = "dev.aura.music"
 compileSdk = 36
 defaultConfig { applicationId = "dev.aura.music"; minSdk = 26; targetSdk = 35; versionCode = 73; versionName = "0.17.5.1"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21; isCoreLibraryDesugaringEnabled = true }
 buildFeatures { compose = true; buildConfig = true }
 buildTypes {
  getByName("release") {
   isDebuggable = false
   isMinifyEnabled = false
   isShrinkResources = false
   signingConfig = signingConfigs.getByName("debug")
  }
 }
 packaging { resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/DEPENDENCIES", "META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
}
dependencies {
 implementation(project(":archivetune-core"))
 implementation(project(":morideobfuscator"))
 implementation("com.jakewharton.timber:timber:5.0.1")
 implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
 implementation(platform("androidx.compose:compose-bom:2025.05.01"))
 implementation("androidx.activity:activity-compose:1.10.1")
 implementation("androidx.browser:browser:1.8.0")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.compose.ui:ui-tooling-preview")
 debugImplementation("androidx.compose.ui:ui-tooling")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
 implementation("androidx.room:room-runtime:2.7.2")
 implementation("androidx.room:room-ktx:2.7.2")
 ksp("androidx.room:room-compiler:2.7.2")
 implementation("androidx.datastore:datastore-preferences:1.1.7")
 implementation("io.coil-kt:coil-compose:2.7.0")
 implementation("androidx.palette:palette-ktx:1.0.0")
 implementation("androidx.media3:media3-exoplayer:1.7.1")
 implementation("androidx.media3:media3-session:1.7.1")
 implementation("androidx.media3:media3-datasource-okhttp:1.7.1")
 implementation("com.squareup.okhttp3:okhttp:5.5.1")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
 coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
 testImplementation("junit:junit:4.13.2")
 androidTestImplementation("androidx.test:runner:1.6.2")
 androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
tasks.withType<Test>().configureEach { systemProperty("aura.live", providers.gradleProperty("liveProvider").orElse("false").get()) }

android { testOptions { unitTests.isIncludeAndroidResources = true } }

// Keep JUnit XML reports; avoid an HTML reporter incompatibility with this preview toolchain.
tasks.withType<Test>().configureEach { reports.html.required.set(false) }

// This engine is loaded from AssetManager, so compiling Kotlin cannot catch its absence.
val verifyPlaybackAssets by tasks.registering {
    val engine = layout.projectDirectory.file("src/main/assets/po_token.html")
    val runtimeAssets = listOf("youtubei/runtime-polyfills.js", "youtubei/youtubei.bundle.js").map {
        rootProject.layout.projectDirectory.file("morideobfuscator/src/main/assets/$it")
    }
    inputs.file(engine)
    inputs.files(runtimeAssets)
    doLast {
        check(engine.asFile.isFile) { "Required playback asset po_token.html is missing" }
        runtimeAssets.forEach { check(it.asFile.isFile && it.asFile.length() > 1000) { "Required YouTube.js runtime asset is missing: ${it.asFile.name}" } }
        val html = engine.asFile.readText()
        listOf("runBotGuard", "createPoTokenMinter", "obtainPoToken").forEach {
            check(Regex("function\\s+$it\\s*\\(").containsMatchIn(html)) {
                "Playback asset is missing the $it entry point"
            }
        }
        check("</script>" in html) { "Playback engine has no bootstrap injection point" }
    }
}
tasks.named("preBuild").configure { dependsOn(verifyPlaybackAssets) }
