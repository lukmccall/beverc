import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.buildconfig) apply false
}

allprojects {
  group = "beverc"
  version = "0.1.0-SNAPSHOT"
}

// The Kotlin the whole build compiles against: the catalog's oldest supported release, or the one
// `-PkotlinVersion=<version>` picks (see settings.gradle.kts and gradle/kotlin-versions.txt).
val kotlinVersion: KotlinVersion = parseKotlinVersion(libs.versions.kotlin.get())

subprojects {
  // Emit Java 11 bytecode: compiler plugins built with beverc (and their users) may target JVM 11.
  plugins.withId("org.jetbrains.kotlin.jvm") {
    extensions.configure<KotlinJvmProjectExtension> {
      compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        // The FIR checker and diagnostics APIs are declared with context parameters, which the
        // compiler only lets us implement or call once the feature is enabled. It was experimental
        // until it became part of the language in 2.4, where the flag is redundant (and warns).
        if (kotlinVersion < KotlinVersion(2, 4, 0)) {
          freeCompilerArgs.add("-Xcontext-parameters")
        }
      }

      // Code that has to differ between Kotlin releases lives next to a source set, one directory per
      // concern, with one variant per release it changed in: `compat/<concern>/<since>/` for `main`,
      // `test-compat/` for `test` and `test-fixtures-compat/` for `testFixtures`. The build compiles the
      // newest variant of each concern that the Kotlin it builds against satisfies.
      val compatRoots = mapOf(
        "main" to "compat",
        "test" to "test-compat",
        "testFixtures" to "test-fixtures-compat"
      )
      sourceSets.configureEach {
        val compatRoot = compatRoots[name]?.let { layout.projectDirectory.dir(it).asFile }
        if (compatRoot != null && compatRoot.isDirectory) {
          kotlin.srcDirs(compatSourceDirsFor(compatRoot, kotlinVersion))
        }
      }
    }
    tasks.withType<JavaCompile>().configureEach {
      options.release = 11
    }
  }
}

/** "2.3.20", "2.3", or a pre-release like "2.5.0-Beta1" (the qualifier is ignored). */
fun parseKotlinVersion(version: String): KotlinVersion {
  val parts = version.substringBefore("-").split(".").map { part ->
    part.toIntOrNull() ?: error("Not a Kotlin version: '$version'")
  }
  require(parts.size in 2..3) { "Not a Kotlin version: '$version'" }
  return KotlinVersion(parts[0], parts[1], parts.getOrElse(2) { 0 })
}

/** One directory per concern under [compatRoot]: the newest `<since>` variant that [kotlin] satisfies. */
fun Project.compatSourceDirsFor(compatRoot: File, kotlin: KotlinVersion): List<File> {
  val concerns = compatRoot.listFiles { file -> file.isDirectory }?.sortedBy { it.name }.orEmpty()
  return concerns.map { concern ->
    val variants = concern.listFiles { file -> file.isDirectory }.orEmpty()
      .associateBy { parseKotlinVersion(it.name) }
    variants.filterKeys { it <= kotlin }.maxByOrNull { it.key }?.value
      ?: error(
        "$path: ${compatRoot.name}/${concern.name} has no variant for Kotlin $kotlin " +
          "(the oldest is ${variants.keys.minOrNull()})."
      )
  }
}
