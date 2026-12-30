import java.security.MessageDigest

plugins {
    id("com.android.application") version "8.8.2"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "org.id4.studio"
    compileSdk = 35
    sourceSets.getByName("main").assets.srcDir(rootProject.file("upstream"))
    // Host-only fault tests. No server, lab or SFTP transaction code in the APK.
    sourceSets.getByName("test").java.srcDir(rootProject.file("checks"))
    sourceSets.getByName("test").java.srcDir(rootProject.file("validation"))
    defaultConfig {
        applicationId = "org.id4.studio"
        minSdk = 30
        targetSdk = 35
        versionCode = providers.gradleProperty("id4Code").orElse("100001").get().toInt()
        versionName = providers.gradleProperty("id4Name").orElse("0.1.0-beta.1").get()
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-lab"
            resValue("string", "app_name", "ID4 Studio Lab")
        }
        getByName("release") { resValue("string", "app_name", "ID4 Studio") }
        create("lab") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-lab"
            isDebuggable = false
            resValue("string", "app_name", "NBT Studio")
        }
        // Local side-by-side trials only. Never use a Lab/production release key.
        create("bench") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".bench"
            isDebuggable = false
            resValue("string", "app_name", "NBT Studio Test")
            val localKey = signingConfigs.getByName("debug")
            signingConfig = localKey.takeIf { it.storeFile?.isFile == true }
        }
    }
    sourceSets.getByName("bench") {
        java.srcDir("src/lab/java")
        res.srcDir("src/lab/res")
    }
    sourceSets.getByName("testBench").java.srcDir("src/testLab/java")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.systemProperty("id4.inventory",rootProject.file("upstream/manual.sha256").absolutePath)
        it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        it.testLogging.showStandardStreams = System.getenv("ID4_RENDER") == "1"
        it.testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
    packaging.resources.merges += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
}

dependencies {
    for (profile in listOf("api", "nbt-classic", "evo-id4", "evo-id5", "evo-id6")) {
        add("labImplementation", project(":modules:$profile"))
        add("benchImplementation", project(":modules:$profile"))
    }
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.github.mwiede:jsch:0.2.24")
    testImplementation("org.apache.sshd:sshd-sftp:2.16.0")
    testImplementation("com.google.jimfs:jimfs:1.3.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// Keep the upstream release independent and unchanged inside the APK.
val checkOfflineModule by tasks.registering {
    val archive = layout.projectDirectory.file("src/main/assets/NBT-Evo-ID4-1.7.2-beta-manual.zip")
    inputs.file(archive)
    doLast {
        val file = archive.asFile
        check(file.length() == 3_171_886L)
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        check(digest.joinToString("") { "%02x".format(it) } == "48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5")
    }
}
tasks.named("preBuild") { dependsOn(checkOfflineModule) }
