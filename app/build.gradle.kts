plugins {
    id("com.android.application") version "8.8.2"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "org.id4.studio"
    compileSdk = 35
    sourceSets.getByName("main").assets.srcDir(rootProject.file("upstream"))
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
            resValue("string", "app_name", "ID4 Studio Lab")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        System.getenv("ID4_TEST_ZIP")?.let { file -> it.systemProperty("id4.zip", file) }
        it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        it.testLogging.showStandardStreams = System.getenv("ID4_RENDER") == "1"
        it.testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
    packaging.resources.merges += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
}

dependencies {
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.github.mwiede:jsch:0.2.24")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
