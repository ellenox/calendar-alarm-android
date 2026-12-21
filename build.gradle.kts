plugins {
    id("com.android.application") version "8.13.1"
    id("org.jetbrains.kotlin.android") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jlleitschuh.gradle.ktlint") version "12.1.2"
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
    id("org.jetbrains.kotlinx.kover") version "0.9.3"
}

android {
    namespace = "com.ellenox.calendaralarm"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ellenox.calendaralarm"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        warningsAsErrors = true
        // Keep update notices visible without making a pinned build fail when upstream releases.
        // Newer Lifecycle releases require AGP 9.2; this baseline deliberately uses AGP 8.13.
        informational += setOf(
            "GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable"
        )
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    // Linear-time regex for user title rules: Android's ICU regex cannot be time-limited.
    implementation("com.google.re2j:re2j:1.8")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

kover {
    reports {
        filters {
            includes {
                packages(
                    "com.ellenox.calendaralarm.domain",
                    "com.ellenox.calendaralarm.application"
                )
            }
        }
        verify { rule { minBound(90) } }
    }
}

val verifyBoundaries by tasks.registering {
    group = "verification"
    val sources = fileTree("src/main/java") { include("**/*.kt") }
    inputs.files(sources)
    doLast {
        sources.forEach { source ->
            val imports = source.readLines().filter { it.startsWith("import ") }
            if ("/domain/" in source.path) {
                check(imports.none { it.contains("android.") || it.contains("androidx.") }) {
                    "Domain must remain Android-free: $source"
                }
            }
            if ("/ui/" in source.path) {
                check(
                    imports.none {
                        it.contains("ContentResolver") || it.contains("AlarmManager") ||
                            it.contains("androidx.datastore") ||
                            it.contains("com.ellenox.calendaralarm.platform.")
                    }
                ) { "UI must use application contracts: $source" }
            }
        }
    }
}

val verifyReleaseManifest by tasks.registering {
    group = "verification"
    dependsOn("processReleaseManifest")
    val manifests = fileTree(layout.buildDirectory.dir("intermediates/merged_manifests/release")) {
        include("**/AndroidManifest.xml")
    }
    inputs.files(manifests)
    doLast {
        check(manifests.files.isNotEmpty()) { "Merged release manifest was not found" }
        manifests.forEach { manifest ->
            val allowed = setOf(
                "android.permission.READ_CALENDAR", "android.permission.POST_NOTIFICATIONS",
                "android.permission.SCHEDULE_EXACT_ALARM",
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "android.permission.VIBRATE", "android.permission.USE_FULL_SCREEN_INTENT",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
                "android.permission.WAKE_LOCK",
                "com.ellenox.calendaralarm.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
            )
            val document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(manifest)
            val nodes = document.getElementsByTagName("uses-permission")
            val actual = (0 until nodes.length).map {
                nodes.item(it).attributes.getNamedItem("android:name").nodeValue
            }.toSet()
            check(actual == allowed) {
                "Unexpected permission change: ${actual - allowed}; missing: ${allowed - actual}"
            }
        }
    }
}

tasks.named("check") {
    dependsOn(
        "ktlintCheck",
        "detekt",
        "koverVerify",
        "assembleDebug",
        "assembleRelease",
        verifyBoundaries,
        verifyReleaseManifest
    )
}
