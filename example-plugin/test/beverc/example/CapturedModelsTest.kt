package beverc.example

import beverc.compiler.handlers.KotlinLikeModelRenderer
import beverc.compiler.handlers.isUpdateTestData
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertEqualsToFile
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.LdcInsnNode
import org.jetbrains.org.objectweb.asm.tree.LineNumberNode
import org.jetbrains.org.objectweb.asm.tree.MethodInsnNode
import org.jetbrains.org.objectweb.asm.tree.TypeInsnNode
import org.junit.jupiter.api.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * Dumps the models baked into this plugin into `testData/capturedModels.generated.txt`.
 *
 * The beverc compiler plugin replaced every `template(...)` and `shape(...)` in `src` with a
 * `beverc.internal.decode*(parts)` call whose `parts` are string constants. This test reads them back from the
 * compiled classes, so the dump shows exactly what the plugin ships, as Kotlin-like source (see
 * [KotlinLikeModelRenderer]), one entry per call site in source order. The box tests check how the models behave;
 * this makes a change to one a readable diff.
 */
class CapturedModelsTest {
  @Test
  fun capturedModels() {
    val output = File(ExamplePluginRegistrar::class.java.protectionDomain.codeSource.location.toURI())
    val calls = classFiles(output).flatMap(::loweredIntrinsics).sortedWith(compareBy({ it.file }, { it.line }))
    check(calls.isNotEmpty()) { "No captured models found in $output" }

    val firstSeenAt = HashMap<String, String>()
    val dump = calls.groupBy { it.file }.entries.joinToString("\n") { (file, inFile) ->
      "// FILE: $file\n\n" + inFile.joinToString("\n") { call ->
        val location = "${call.file.substringAfterLast('/')}:${call.line}"
        val header = "// $location: ${call.intrinsic}"
        when (val first = firstSeenAt.putIfAbsent(call.encoded, location)) {
          null -> "$header\n${KotlinLikeModelRenderer.renderIntrinsic(call.intrinsic, call.encoded)}\n"
          else -> "$header\n// (the same model as $first)\n"
        }
      }
    }
    val expected = File("example-plugin/testData/capturedModels.generated.txt")
    // A plain JUnit test: `-PupdateTestData` is handled here, not by the compiler test framework.
    if (isUpdateTestData) expected.writeText(dump) else assertEqualsToFile(expected, dump)
  }

  private class LoweredIntrinsic(val file: String, val line: Int, val intrinsic: String, val encoded: String)

  /**
   * The `decode*` calls of one class file. The compiler builds the `parts` vararg right before the call:
   * `new String[n]`, kept on the stack or in a local, then for each element the array, its index, its constant and
   * `aastore`. Anything else in between means the call's argument is not such an array.
   */
  private fun loweredIntrinsics(classFile: ByteArray): List<LoweredIntrinsic> {
    val node = ClassNode().also { ClassReader(classFile).accept(it, ClassReader.SKIP_FRAMES) }
    // Under the package directory: two files of the same name in different packages are separate.
    val file = node.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } +
      (node.sourceFile ?: node.name)
    val sourceLines = sourceLineCount(node)
    return node.methods.flatMap { method ->
      var line = 0
      var parts: MutableList<String>? = null
      method.instructions.mapNotNull { instruction ->
        when {
          instruction is LineNumberNode -> line = instruction.line
          instruction.opcode < 0 -> {} // Labels and frames.
          instruction is TypeInsnNode && instruction.opcode == Opcodes.ANEWARRAY &&
            instruction.desc == "java/lang/String" -> parts = mutableListOf()
          instruction is LdcInsnNode && instruction.cst is String -> parts?.add(instruction.cst as String)
          instruction is MethodInsnNode && instruction.owner == INTRINSICS_CLASS &&
            instruction.name in KotlinLikeModelRenderer.INTRINSICS -> {
            val encoded = parts?.joinToString("") ?: error("No model parts before ${instruction.name} in $file:$line")
            parts = null
            // A line past the end of the file is in code inlined from another file: it is listed there.
            return@mapNotNull LoweredIntrinsic(file, line, instruction.name, encoded).takeIf { line <= sourceLines }
          }
          instruction.opcode !in ARRAY_BUILDING -> parts = null
        }
        null
      }
    }
  }

  /** The lines of the class's own source file: its SMAP maps the lines after them to inlined code. */
  private fun sourceLineCount(node: ClassNode): Int =
    node.sourceDebug?.let { SMAP_SOURCE_LINES.find(it) }?.groupValues?.get(1)?.toInt() ?: Int.MAX_VALUE

  /** The class files of this plugin, in a stable order: a directory of classes, or the jar on the test classpath. */
  private fun classFiles(output: File): List<ByteArray> =
    if (output.isDirectory) {
      output.walk().filter { it.extension == "class" }.sortedBy { it.path }.map { it.readBytes() }.toList()
    } else {
      ZipFile(output).use { jar ->
        jar.entries().asSequence().filter { it.name.endsWith(".class") }.sortedBy { it.name }
          .map { jar.getInputStream(it).use { input -> input.readBytes() } }.toList()
      }
    }

  private companion object {
    /** `beverc.internal.decode*` are top-level functions of `Intrinsics.kt`, `@file:JvmName("BevercIntrinsics")`. */
    const val INTRINSICS_CLASS = "beverc/internal/BevercIntrinsics"

    /** The instructions that fill the `parts` array, besides its constants. */
    val ARRAY_BUILDING = setOf(
      Opcodes.DUP, Opcodes.ASTORE, Opcodes.ALOAD, Opcodes.AASTORE, Opcodes.BIPUSH, Opcodes.SIPUSH, Opcodes.LDC,
      Opcodes.ICONST_0, Opcodes.ICONST_1, Opcodes.ICONST_2, Opcodes.ICONST_3, Opcodes.ICONST_4, Opcodes.ICONST_5,
    )

    /** The first line section of a Kotlin SMAP: `1#1,<n>:1`, the class's own file's lines 1..n. */
    val SMAP_SOURCE_LINES = Regex("""\*L\n1#1,(\d+):1\n""")
  }
}
