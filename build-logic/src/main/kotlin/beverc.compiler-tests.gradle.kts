/*
 * Box and diagnostic tests on the Kotlin compiler's internal test framework, for a module with `testData/`:
 * the source sets, the test-framework dependencies, the libraries the framework loads at run time, and the
 * `generateTests` task that writes the JUnit runners into `build/test-gen` before the tests compile.
 *
 * The module names its test generator:
 *
 * ```
 * compilerTests {
 *   generatorMainClass = "beverc.compiler.GenerateTestsKt"
 * }
 * ```
 */

plugins {
  java
  `java-test-fixtures`
  idea
}

interface CompilerTestsExtension {
  /** The main class of the module's test generator (`GenerateTests.kt`). */
  val generatorMainClass: Property<String>
}

val compilerTests = extensions.create<CompilerTestsExtension>("compilerTests")

// Type-safe `libs` accessors are not generated for precompiled script plugins.
val libs = the<VersionCatalogsExtension>().named("libs")
fun library(alias: String) = libs.findLibrary(alias).get()

val testDataDir = layout.projectDirectory.dir("testData")
val testGenDirectory = layout.buildDirectory.dir("test-gen")

sourceSets {
  main {
    java.setSrcDirs(listOf("src"))
    resources.setSrcDirs(listOf("resources"))
  }
  testFixtures {
    java.setSrcDirs(listOf("test-fixtures"))
  }
  test {
    java.setSrcDirs(listOf("test", testGenDirectory))
    resources.setSrcDirs(listOf(testDataDir))
  }
}

idea {
  // This is needed until IDEA fixes IDEA-339729.
  module.generatedSourceDirs.add(testGenDirectory.get().asFile)
}

val testArtifacts: Configuration = configurations.create("testArtifact")

dependencies {
  testFixturesApi(library("kotlin-test-junit5"))
  testFixturesApi(library("kotlin-test-framework"))
  testFixturesApi(library("kotlin-compiler"))
  testFixturesRuntimeOnly(library("junit"))

  // Dependencies required to run the internal test framework.
  testArtifacts(library("kotlin-stdlib"))
  testArtifacts(library("kotlin-stdlib-jdk8"))
  testArtifacts(library("kotlin-reflect"))
  testArtifacts(library("kotlin-test"))
  testArtifacts(library("kotlin-script-runtime"))
  testArtifacts(library("kotlin-annotations-jvm"))
}

tasks.test {
  // ./gradlew test -PupdateTestData rewrites expected test data from the actual results.
  if (project.hasProperty("updateTestData")) systemProperty("kotlin.test.update.test.data", "true")
  dependsOn(testArtifacts)

  useJUnitPlatform()
  workingDir = rootDir

  // Properties required to run the internal test framework.
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib", "kotlin-stdlib")
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib-jdk8", "kotlin-stdlib-jdk8")
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-reflect", "kotlin-reflect")
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-test", "kotlin-test")
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-script-runtime", "kotlin-script-runtime")
  setLibraryProperty("org.jetbrains.kotlin.test.kotlin-annotations-jvm", "kotlin-annotations-jvm")

  systemProperty("idea.ignore.disabled.plugins", "true")
  systemProperty("idea.home.path", rootDir)
}

val generateTests = tasks.register<JavaExec>("generateTests") {
  inputs.dir(testDataDir)
    .withPropertyName("testData")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  outputs.dir(testGenDirectory)
    .withPropertyName("generatedTests")

  classpath = sourceSets.testFixtures.get().runtimeClasspath
  mainClass.set(compilerTests.generatorMainClass)
  workingDir = rootDir
  args(
    listOf(
      testGenDirectory.get().asFile.absolutePath,
      testDataDir.asFile.absolutePath,
    )
  )
}

// The generated runners are test sources. `compileTestKotlin` exists once the module applies the Kotlin plugin.
plugins.withId("org.jetbrains.kotlin.jvm") {
  tasks.named("compileTestKotlin") {
    dependsOn(generateTests)
  }
}

fun Test.setLibraryProperty(propName: String, jarName: String) {
  val path = testArtifacts.files
    .find { """$jarName-\d.*""".toRegex().matches(it.name) }
    ?.absolutePath
    ?: return
  systemProperty(propName, path)
}
