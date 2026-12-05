package beverc.example

import beverc.compiler.handlers.KotlinLikeModelRenderer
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
        val location = "${call.file}:${call.line}"
        val header = "// $location: ${call.intrinsic}"
        when (val first = firstSeenAt.putIfAbsent(call.encoded, location)) {
          null -> "$header\n${KotlinLikeModelRenderer.renderIntrinsic(call.intrinsic, call.encoded)}\n"
          else -> "$header\n// (the same model as $first)\n"
        }
      }
    }
    assertEqualsToFile(File("example-plugin/testData/capturedModels.generated.txt"), dump)
  }

  private class LoweredIntrinsic(val file: String, val line: Int, val intrinsic: String, val encoded: String)

  /**
   * The `decode*` calls of one class file. The compiler builds the `parts` vararg as `new String[n]` followed by one
   * constant per element, right before the call, so the constants since the last `String[]` are the model.
   */
  private fun loweredIntrinsics(classFile: ByteArray): List<LoweredIntrinsic> {
    val node = ClassNode().also { ClassReader(classFile).accept(it, ClassReader.SKIP_FRAMES) }
    val file = node.sourceFile ?: node.name
    return node.methods.flatMap { method ->
      var line = 0
      var parts: MutableList<String>? = null
      method.instructions.mapNotNull { instruction ->
        when {
          instruction is LineNumberNode -> line = instruction.line
          instruction is TypeInsnNode && instruction.opcode == Opcodes.ANEWARRAY &&
            instruction.desc == "java/lang/String" -> parts = mutableListOf()
          instruction is LdcInsnNode && instruction.cst is String -> parts?.add(instruction.cst as String)
          instruction is MethodInsnNode && instruction.owner == INTRINSICS_CLASS &&
            instruction.name.startsWith("decode") -> {
            val encoded = parts?.joinToString("") ?: error("No model parts before ${instruction.name} in $file:$line")
            parts = null
            return@mapNotNull LoweredIntrinsic(file, line, instruction.name, encoded)
          }
        }
        null
      }
    }
  }

  /** The class files of this plugin: a directory of classes, or the jar Gradle puts on the test classpath. */
  private fun classFiles(output: File): List<ByteArray> =
    if (output.isDirectory) {
      output.walk().filter { it.extension == "class" }.map { it.readBytes() }.toList()
    } else {
      ZipFile(output).use { jar ->
        jar.entries().asSequence().filter { it.name.endsWith(".class") }
          .map { jar.getInputStream(it).use { input -> input.readBytes() } }.toList()
      }
    }

  private companion object {
    /** `beverc.internal.decode*` are top-level functions of `Intrinsics.kt`, `@file:JvmName("BevercIntrinsics")`. */
    const val INTRINSICS_CLASS = "beverc/internal/BevercIntrinsics"
  }
}
