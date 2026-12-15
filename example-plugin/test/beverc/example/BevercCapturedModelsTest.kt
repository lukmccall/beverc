package beverc.example

import beverc.compiler.handlers.KotlinLikeModelRenderer
import beverc.model.ClassShape
import beverc.model.ModelNode
import beverc.model.ModelSymbol
import beverc.model.ModelWriter
import beverc.compiler.handlers.isUpdateTestData
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertEqualsToFile
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.LineNumberNode
import org.jetbrains.org.objectweb.asm.tree.MethodInsnNode
import org.junit.jupiter.api.Test
import java.io.File
import java.util.IdentityHashMap
import java.util.zip.ZipFile

/**
 * Dumps the models baked into this plugin into `testData/capturedModels.generated.txt`.
 *
 * The beverc compiler plugin replaced every `template(...)` and `shape(...)` in `src` with a call of a generated
 * `beverc$model$<n>()` function that constructs the model. This test finds those calls in the compiled classes and
 * runs the functions, so the dump shows exactly what the plugin ships, as Kotlin-like source (see
 * [KotlinLikeModelRenderer]), one entry per call site in source order. The box tests check how the models behave;
 * this makes a change to one a readable diff.
 */
class BevercCapturedModelsTest {
  @Test
  fun capturedModels() {
    val output = File(ExamplePluginRegistrar::class.java.protectionDomain.codeSource.location.toURI())
    val calls = classFiles(output).flatMap(::loweredIntrinsics).sortedWith(compareBy({ it.file }, { it.line }))
    check(calls.isNotEmpty()) { "No captured models found in $output" }

    val firstSeenAt = HashMap<Any, String>()
    val dump = calls.groupBy { it.file }.entries.joinToString("\n") { (file, inFile) ->
      "// FILE: $file\n\n" + inFile.joinToString("\n") { call ->
        val location = "${call.file.substringAfterLast('/')}:${call.line}"
        val header = "// $location: ${call.kind}"
        when (val first = firstSeenAt.putIfAbsent(call.encoded, location)) {
          null -> "$header\n${KotlinLikeModelRenderer.renderModel(call.model)}\n"
          else -> "$header\n// (the same model as $first)\n"
        }
      }
    }
    val expected = File("example-plugin/testData/capturedModels.generated.txt")
    // A plain JUnit test: `-PupdateTestData` is handled here, not by the compiler test framework.
    if (isUpdateTestData) expected.writeText(dump) else assertEqualsToFile(expected, dump)
  }

  private class LoweredIntrinsic(val file: String, val line: Int, val kind: String, val model: Any) {
    /** Identifies the model: equal models are listed once. */
    val encoded: Any = (model as ModelNode).write(Structure())
  }

  /**
   * What a node writes, as nested lists: `[tag, field, ...]`. A [ModelSymbol] gets a number in the order of first
   * appearance, `value#1`, so equal structures also share the same symbols.
   */
  private class Structure : ModelWriter<Any> {
    private val numbers = IdentityHashMap<ModelSymbol, Int>()

    override fun node(node: ModelNode, tag: String, vararg fields: Any?): Any {
      val head = if (node is ModelSymbol) "$tag#${numbers.getOrPut(node) { numbers.size + 1 }}" else tag
      return listOf(head) + fields.map(::field)
    }

    private fun field(value: Any?): Any? = when (value) {
      is ModelNode -> value.write(this)
      is List<*> -> value.map(::field)
      else -> value
    }
  }

  /**
   * The model builder calls of one class file: `beverc$model$<n>()`, or its synthetic accessor when called from another
   * class of the file. The builder of a template lambda's model is called right before `bindLambdaTemplate`.
   */
  private fun loweredIntrinsics(classFile: ByteArray): List<LoweredIntrinsic> {
    val node = ClassNode().also { ClassReader(classFile).accept(it, ClassReader.SKIP_FRAMES) }
    // Under the package directory: two files of the same name in different packages are separate.
    val file = node.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } +
      (node.sourceFile ?: node.name)
    val sourceLines = sourceLineCount(node)
    return node.methods.filterNot { BUILDER_PREFIX in it.name }.flatMap { method ->
      var line = 0
      method.instructions.mapNotNull { instruction ->
        if (instruction is LineNumberNode) line = instruction.line
        if (instruction !is MethodInsnNode || !BUILDER.matches(instruction.name)) return@mapNotNull null
        val model = Class.forName(instruction.owner.replace('/', '.')).getDeclaredMethod(instruction.name)
          .apply { isAccessible = true }.invoke(null)
        var next = instruction.next
        while (next != null && next.opcode < 0) next = next.next // Labels, line numbers and frames.
        val kind = when {
          model is ClassShape -> "classShape"
          next is MethodInsnNode && next.owner == INTRINSICS_CLASS && next.name == BIND_LAMBDA -> "lambdaTemplate"
          else -> "functionTemplate"
        }
        // A line past the end of the file is in code inlined from another file: it is listed there.
        LoweredIntrinsic(file, line, kind, model).takeIf { line <= sourceLines }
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
    /** `beverc.internal.bindLambdaTemplate` is a top-level function of `Intrinsics.kt`, `@file:JvmName("BevercIntrinsics")`. */
    const val INTRINSICS_CLASS = "beverc/internal/BevercIntrinsics"
    const val BIND_LAMBDA = "bindLambdaTemplate"

    /** The generated functions: `beverc$model$<n>` builds a model, `beverc$model$<n>$<m>` a part of one. */
    const val BUILDER_PREFIX = "beverc\$model\$"

    /** A call of a model's builder, directly or through a synthetic accessor. */
    val BUILDER = Regex("(?:" + Regex.escape("access$") + ")?" + Regex.escape(BUILDER_PREFIX) + "\\d+")

    /** The first line section of a Kotlin SMAP: `1#1,<n>:1`, the class's own file's lines 1..n. */
    val SMAP_SOURCE_LINES = Regex("""\*L\n1#1,(\d+):1\n""")
  }
}
