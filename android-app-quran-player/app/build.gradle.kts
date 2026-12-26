import java.util.Properties
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// There is no native build. Recite & review once bundled a Quran-tuned Whisper model and ran it
// through whisper.cpp — ~58MB of model plus an NDK dependency — then moved to the platform speech
// service. Both are gone: see CHANGELOG for why the feature was withdrawn.

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

android {
    // Code package stays com.quran.learnedplayer. Play Store id is applicationId below.
    namespace = "com.quran.learnedplayer"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.quran.learnedayahs"
        minSdk = 26
        // Android 16. From Android 15 on, apps targeting 35+ draw edge to edge; MainActivity keeps
        // every screen inside the safe area.
        targetSdk = 36
        versionCode = 53
        versionName = "1.6.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Test builds only, for the `preview` build type below. Committed on purpose, password
        // and all: it signs an app with its own package name, so it can never update or stand in
        // for the Play Store app, and a fixed key lets one preview install update the next.
        create("preview") {
            storeFile = file("preview.keystore")
            storePassword = "learned-ayahs-preview"
            keyAlias = "preview"
            keyPassword = "learned-ayahs-preview"
        }
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Without keystore.properties (CI, a fresh clone) the release build is signed with the
            // debug key, so it can still be installed and checked; Play needs the upload key.
            signingConfig = signingConfigs.getByName(if (keystorePropertiesFile.exists()) "release" else "debug")
            // R8: shrinks, optimizes and obfuscates the release build. Play uploads the mapping
            // (app/build/outputs/mapping/release/mapping.txt) with the bundle to read crash traces.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // A release build to try on a phone next to the Play Store install: its own package name
        // (com.quran.learnedayahs.preview), its own data, the label "Learned Ayahs (test)"
        // (src/preview/res) and the preview key. `./gradlew assemblePreview`; CI uploads it.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            signingConfig = signingConfigs.getByName("preview")
            matchingFallbacks += listOf("release")
        }
    }

    // Name the output APK with the version so it is easy to track, e.g.
    // LearnedAyahsPlayer-v1.0.12-debug.apk
    applicationVariants.all {
        val variant = this
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            output.outputFileName =
                "LearnedAyahsPlayer-v${variant.versionName}-${variant.buildType.name}.apk"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// Recite & review listens with the web app's own engine and judge, so that both apps judge alike.
// They are packaged from web-app/ at build time; never keep a second copy here.
abstract class PackageReciteEngine @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val webJs: DirectoryProperty

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @TaskAction
    fun copy() {
        files.sync {
            from(webJs) {
                include("lib/recite/**", "core/reciteJudge.js", "core/reciteEngine.js", "services/reciteWorker.js")
            }
            into(out.dir("recite"))
        }
    }
}

val packageReciteEngine = tasks.register<PackageReciteEngine>("packageReciteEngine") {
    webJs.set(rootProject.layout.projectDirectory.dir("../web-app/static/js"))
}

// Stand-ins for Recite & review's engine and microphone, for the unit and the instrumented tests.
listOf("test", "androidTest").forEach { android.sourceSets.getByName(it).java.srcDir("src/sharedTest/java") }

// The device bench for Recite & review (tools/recite-bench/README.md): an activity that plays recorded
// recitation into the real engine. Only in a preview build made with -PreciteBench, never a shipped one.
if (project.hasProperty("reciteBench")) {
    android.sourceSets.getByName("preview") {
        java.srcDir("src/bench/java")
        manifest.srcFile("src/bench/AndroidManifest.xml")
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(packageReciteEngine, PackageReciteEngine::out)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    testImplementation(composeBom)

    implementation("androidx.window:window:1.4.0")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    // The hidden WebView that runs Recite & review's engine: a local origin, and binary messages.
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
    // QR code on the video's closing card. Encode only — no camera.
    implementation("com.google.zxing:core:3.5.3")

    // Local JVM unit tests (Robolectric supplies SharedPreferences + org.json off-device).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation("androidx.test:core-ktx:1.5.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    // Compose UI tests on the JVM (Robolectric), for screens that need no device: ContentChoicesTest.
    testImplementation("androidx.compose.ui:ui-test-junit4")

    // Instrumented end-to-end tests (Espresso + Compose UI test).
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test:rules:1.5.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
