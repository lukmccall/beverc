package beverc.compiler.handlers

import beverc.model.ClassShape
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.util.dumpKotlinLike
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.test.backend.handlers.AbstractIrHandler
import org.jetbrains.kotlin.test.backend.handlers.IrTextDumpHandler.Companion.groupWithTestFiles
import org.jetbrains.kotlin.test.backend.ir.IrBackendInput
import org.jetbrains.kotlin.test.model.BackendKind
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.utils.MultiModuleInfoDumper

/**
 * Dumps what the beverc plugin generated into `*.generated.txt`: the models it lowered `template(...)` and `shape(...)`
 * to, one per call site. The stock `DUMP_IR` prints the whole test file, with each model as the encoded string constants
 * that decode it; here each model is read back from them (see [GeneratedModelReader]) and rendered as Kotlin-like
 * source (see [KotlinLikeModelRenderer]):
 *
 *     // box(): functionTemplate
 *     fun greeting(name: String): String {
 *       return "Hello, ${name}!"
 *     }
 */
class CapturedModelsDumpHandler(
  testServices: TestServices,
  artifactKind: BackendKind<IrBackendInput>,
) : AbstractIrHandler(testServices, artifactKind) {
  private val dumper = MultiModuleInfoDumper("// MODULE: %s")

  override fun processModule(module: TestModule, info: IrBackendInput) {
    // The files of the modules this one `dependsOn` (multiplatform) are compiled with it: each goes under its own
    // module.
    val irFiles = info.irModuleFragment.files
      .groupWithTestFiles(testServices, ordered = true)
      .mapNotNull { (owner, irFile) -> owner?.takeUnless { it.second.isAdditional }?.let { it.first to irFile } }
    for ((fileModule, irFile) in irFiles) {
      val calls = irFile.loweredIntrinsics()
      if (calls.isEmpty()) continue
      val builder = dumper.builderForModule(fileModule)
      if (irFiles.size > 1) builder.appendLine("// FILE: ${irFile.fileEntry.name.substringAfterLast('/')}")
      for (call in calls) builder.appendLine(call)
    }
  }

  override fun processAfterAllModules(someAssertionWasFailed: Boolean) {
    testServices.checkGeneratedDump(DUMP_EXTENSION, dumper, someAssertionWasFailed)
  }

  companion object {
    const val DUMP_EXTENSION = "generated.txt"
  }
}

/** Each model built in this file, rendered with the declaration it is built in. */
private fun IrFile.loweredIntrinsics(): List<String> = buildList {
  val owners = ArrayDeque<IrDeclarationWithName>()
  acceptChildrenVoid(object : IrVisitorVoid() {
    override fun visitElement(element: IrElement) {
      // The functions decoding the models are not where they are used.
      if (element is IrFunction && GeneratedModelReader.isGenerated(element)) return
      // Lambdas and local variables are not owners: a call inside one is reported for the declaration around it.
      val owner = when (element) {
        is IrFunction -> element.takeIf { it.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA }
        is IrProperty, is IrClass -> element as IrDeclarationWithName
        else -> null
      }
      if (element is IrCall) {
        val rendered = element.renderIfLowered(owners.lastOrNull())
        if (rendered != null) {
          add(rendered)
          return
        }
      }
      if (owner != null) owners.addLast(owner)
      element.acceptChildrenVoid(this)
      if (owner != null) owners.removeLast()
    }
  })
}

/**
 * The call and its model, if this is the lowered `template(...)` or `shape(...)`: a call of a model's builder, or for a
 * template lambda, of `bindLambdaTemplate(captured, <builder call>)`.
 */
private fun IrCall.renderIfLowered(owner: IrDeclarationWithName?): String? {
  val location = owner?.let { if (it is IrFunction) "${it.qualifiedName}()" else it.qualifiedName } ?: "<file>"
  if (symbol.owner.kotlinFqName == GeneratedModelReader.BIND_LAMBDA) {
    // The values a template lambda captured, bound to its model.
    val captured = arguments[0]!!.dumpKotlinLike().trim()
    val model = GeneratedModelReader.read(arguments[1]!!)
    return "// $location: lambdaTemplate(captured = $captured)\n${KotlinLikeModelRenderer.renderModel(model)}\n"
  }
  if (!GeneratedModelReader.isBuilderCall(this)) return null
  val model = GeneratedModelReader.read(this)
  val kind = if (model is ClassShape) "classShape" else "functionTemplate"
  return "// $location: $kind\n${KotlinLikeModelRenderer.renderModel(model)}\n"
}

/** `Outer.Inner.name`: the names of the declarations around this one in its file, without the package. */
private val IrDeclarationWithName.qualifiedName: String
  get() = generateSequence(this) { it.parent as? IrDeclarationWithName }.toList().asReversed()
    .joinToString(".") { it.name.asString() }
