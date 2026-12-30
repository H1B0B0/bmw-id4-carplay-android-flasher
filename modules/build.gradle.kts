// SPDX-License-Identifier: GPL-3.0-only
// Plain JVM libraries, each testable without an Android device or vehicle.
tasks.register("test") { dependsOn(subprojects.map { it.path + ":test" }) }
subprojects {
    apply(plugin = "java-library")
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    dependencies {
        if (project.name != "api") add("api", project(":modules:api"))
        add("testImplementation", "junit:junit:4.13.2")
    }
}
