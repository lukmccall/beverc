package beverc.example

import beverc.compiler.handlers.orphanedDumps
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class GeneratedDumpsTest {
  @Test
  fun everyDumpHasItsTest() {
    // Not testData itself: capturedModels.generated.txt is CapturedModelsTest's.
    val orphans = listOf("box", "diagnostics").flatMap { orphanedDumps(File("example-plugin/testData/$it")) }
    assertEquals(emptyList<String>(), orphans.map { it.path }, "Dumps whose test file is gone; delete them")
  }
}
