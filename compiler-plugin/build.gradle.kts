plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.buildconfig)
  id("beverc.compiler-tests")
}

compilerTests {
  generatorMainClass = "beverc.compiler.GenerateTestsKt"
}

// beverc-runtime is needed on the classpath of code compiled in tests (the `template()` intrinsic, annotations).
val bevercRuntime = configurations.dependencyScope("bevercRuntime") {
  isTransitive = false
}
val bevercRuntimeClasspath = configurations.resolvable("bevercRuntimeClasspath") {
  extendsFrom(bevercRuntime.get())
}

dependencies {
  compileOnly(libs.kotlin.compiler)
  // The template model + codec (and the shared IR signature renderer) are used by the plugin itself.
  implementation(project(":beverc-runtime"))

  // The dump handler decodes and renders the captured models.
  testFixturesImplementation(project(":beverc-runtime"))

  bevercRuntime(project(":beverc-runtime"))
}

buildConfig {
  useKotlinOutput {
    internalVisibility = true
  }

  packageName("beverc.compiler")
  buildConfigField("String", "KOTLIN_PLUGIN_ID", "\"beverc\"")
}

tasks.test {
  dependsOn(bevercRuntimeClasspath)
  systemProperty("bevercRuntime.classpath", bevercRuntimeClasspath.get().asPath)
}

kotlin {
  compilerOptions {
    optIn.add("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
    optIn.add("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
  }
}

tasks.compileKotlin {
  compilerOptions.optIn.add("beverc.BevercInternalApi")
}
