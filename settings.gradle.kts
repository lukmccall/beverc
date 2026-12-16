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
  versionCatalogs {
    create("libs") {
      // Everything here links against compiler internals, so it is built and tested once per
      // supported Kotlin release (see gradle/kotlin-versions.txt): `-PkotlinVersion=<version>` swaps
      // the Kotlin the whole build uses. Without it the catalog's own `kotlin` (the oldest supported
      // release) applies.
      providers.gradleProperty("kotlinVersion").orNull?.let { version("kotlin", it) }
    }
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
