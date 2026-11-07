plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// google-services.json kommt aus der Firebase-Konsole (siehe README). Ohne sie baut und laeuft
// die App trotzdem - das Jahr kommt dann nur aus Deezer statt von Gemini.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Version = Anzahl Commits, lokal und in der CI gleich (dort mit fetch-depth: 0). So ist jede neue APK hoeher
// als die vorige und laesst sich drueber installieren. Ohne git (z.B. ZIP-Download): 1.
val commits = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

android {
    namespace = "com.yfroe.songquiz"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.yfroe.songquiz"
        minSdk = 26
        targetSdk = 37
        versionCode = commits
        versionName = "$commits"
    }

    buildTypes {
        release {
            // Compose ist ohne R8 und mit Debug-Pruefungen langsamer, und die App hat viel Animation. Dazu 2,6 statt 16 MB.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // ponytail: Debug-Schluessel, damit die APK sich ueber lokale Builds installieren laesst; fuer den Play Store eigener Schluessel.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.VERSION_NAME fuers Setup
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")

    implementation(platform("com.google.firebase:firebase-bom:35.0.0"))
    implementation("com.google.firebase:firebase-ai")
    implementation("com.google.firebase:firebase-appcheck-debug")

    testImplementation("junit:junit:4.13.2")
    // Echtes org.json fuer Unit-Tests; das aus android.jar ist dort nur ein Platzhalter ("Stub!").
    testImplementation("org.json:json:20240303")
}
