package beverc.compiler

import beverc.compiler.handlers.orphanedDumps
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class GeneratedDumpsTest {
  @Test
  fun everyDumpHasItsTest() {
    val orphans = orphanedDumps(File("compiler-plugin/testData")).map { it.path }
    assertEquals(emptyList<String>(), orphans, "Dumps whose test file is gone; delete them")
  }
}
