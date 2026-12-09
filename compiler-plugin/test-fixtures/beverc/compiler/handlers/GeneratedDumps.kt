package beverc.compiler.handlers

import org.jetbrains.kotlin.test.Assertions
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.utils.MultiModuleInfoDumper
import org.jetbrains.kotlin.test.utils.withExtension
import java.io.File

/** `./gradlew test -PupdateTestData`: expected test data is rewritten from the actual results. */
val isUpdateTestData: Boolean
  get() = System.getProperty("kotlin.test.update.test.data") == "true"

/**
 * Checks a dump of what the plugin generated against [expectedFile]. When nothing was generated ([dump] is `null`) the
 * file must not exist; `-PupdateTestData` deletes it.
 *
 * Nothing is checked after an earlier failure: the dump may then be partial, and checking it could rewrite or delete a
 * valid expected file.
 */
fun Assertions.checkGeneratedDump(expectedFile: File, dump: String?, someAssertionWasFailed: Boolean) {
  if (someAssertionWasFailed) return
  when {
    dump != null -> assertEqualsToFile(expectedFile, dump)
    !expectedFile.exists() -> {}
    isUpdateTestData -> expectedFile.delete()
    // Not `assertFileDoesntExist`: it deletes the file first, and its failure needs a newer JUnit than ours.
    else -> throw AssertionError(
      "The plugin generated nothing, but ${expectedFile.name} exists. Delete it or run with -PupdateTestData.",
    )
  }
}

/** [checkGeneratedDump] of what [dumper] collected against the test's `<name>.<extension>` file. */
fun TestServices.checkGeneratedDump(extension: String, dumper: MultiModuleInfoDumper, someAssertionWasFailed: Boolean) {
  val expectedFile = moduleStructure.originalTestDataFiles.first().withExtension(extension)
  val dump = if (dumper.isEmpty()) null else dumper.generateResultingDump()
  assertions.checkGeneratedDump(expectedFile, dump, someAssertionWasFailed)
}

/**
 * The dumps under [testDataDir] whose test file is gone (deleted or renamed), so that no test checks them anymore. A
 * dump `name.generated.<kind>` belongs to the test file `name.kt` next to it.
 */
fun orphanedDumps(testDataDir: File): List<File> = testDataDir.walk()
  .filter { it.isFile && ".generated." in it.name }
  .filterNot { File(it.parentFile, it.name.substringBefore(".generated.") + ".kt").exists() }
  .sorted()
  .toList()
