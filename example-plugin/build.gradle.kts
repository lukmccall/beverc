plugins {
  alias(libs.plugins.kotlin.jvm)
  id("beverc.compiler-tests")
}

/*
 * A compiler plugin written with beverc. Its main source set is compiled *with the beverc compiler plugin*,
 * which turns `@Template` functions into template models embedded in this plugin's binary.
 */

compilerTests {
  generatorMainClass = "beverc.example.GenerateTestsKt"
}

dependencies {
  // Apply beverc to the compilation of this plugin (the Gradle plugin in :gradle-plugin does the same).
  kotlinCompilerPluginClasspathMain(project(":compiler-plugin"))

  compileOnly(libs.kotlin.compiler)
  // In a published plugin this would be shaded into the plugin jar.
  implementation(project(":beverc-runtime"))

  testFixturesImplementation(project(":beverc-runtime"))
  // The dump handlers share checkGeneratedDump with the capture tests, and CapturedModelsTest renders this plugin's
  // captured models with their Kotlin-like renderer.
  testFixturesImplementation(testFixtures(project(":compiler-plugin")))
  testImplementation(testFixtures(project(":compiler-plugin")))
}

kotlin {
  compilerOptions {
    optIn.add("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
  }
}
