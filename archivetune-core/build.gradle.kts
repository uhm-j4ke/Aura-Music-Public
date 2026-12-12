plugins { kotlin("jvm"); kotlin("plugin.serialization") }
kotlin { jvmToolchain(21) }
dependencies {
 implementation("io.ktor:ktor-client-core:3.6.0")
 implementation("io.ktor:ktor-client-okhttp:3.6.0")
 implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.5.1")
 implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
 implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
 implementation("io.ktor:ktor-client-encoding:3.6.0")
 implementation("org.brotli:dec:0.1.2")
 implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
 implementation("com.google.re2j:re2j:1.8")
}
