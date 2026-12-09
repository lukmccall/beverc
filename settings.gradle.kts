pluginManagement {
  // Convention plugins: `beverc.compiler-tests`.
  includeBuild("build-logic")
  repositories {
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositories {
    mavenCentral()
  }
}

rootProject.name = "beverc"

// Library used by plugin authors: template API, template model, FIR/IR materializers.
include("beverc-runtime")
// The beverc compiler plugin itself: turns `@Template` Kotlin code into template models.
include("compiler-plugin")
// A sample compiler plugin written with beverc (end-to-end proof of the approach).
include("example-plugin")
// Gradle plugin applying beverc to a plugin author's project.
include("gradle-plugin")
