plugins {
    id("com.android.application") version "9.4.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20"
}

val bundleCatalog = tasks.register<Copy>("bundleCatalog") {
    from(rootProject.file("catalog.json"))
    into(layout.buildDirectory.dir("generated/catalog"))
}
tasks.named("preBuild") { dependsOn(bundleCatalog) }

android {
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/catalog").get().asFile)
    namespace = "io.github.inahotech.inahostore"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "io.github.inahotech.inahostore"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "1.0.10"
    }
    val passwordFile = rootProject.file(".local/signing.txt")
    if (passwordFile.exists()) {
        val localKey = signingConfigs.create("localRelease") {
            storeFile = rootProject.file(".local/inaho.jks")
            storePassword = passwordFile.readText().trim()
            keyAlias = "inaho"
            keyPassword = storePassword
        }
        buildTypes.getByName("release").signingConfig = localKey
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/versions/**")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("io.noties.markwon:core:4.6.2")
    testImplementation("junit:junit:4.13.2")
}
