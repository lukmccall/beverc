plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
}

sourceSets {
  main {
    java.setSrcDirs(listOf("src"))
  }
  test {
    java.setSrcDirs(listOf("test"))
  }
}

dependencies {
  api(libs.kotlinx.serialization.core)

  // The FIR/IR materializers run inside the compiler of the *target* compilation,
  // so the compiler is provided by the environment.
  compileOnly(libs.kotlin.compiler)

  testImplementation(libs.kotlin.compiler)
  testImplementation(libs.kotlin.test.junit5)
}

kotlin {
  explicitApi()
}

tasks.compileKotlin {
  compilerOptions {
    optIn.add("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")
    optIn.add("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
    optIn.add("org.jetbrains.kotlin.fir.extensions.ExperimentalTopLevelDeclarationsGenerationApi")
    optIn.add("beverc.BevercInternalApi")
  }
}

tasks.test {
  useJUnitPlatform()
}
