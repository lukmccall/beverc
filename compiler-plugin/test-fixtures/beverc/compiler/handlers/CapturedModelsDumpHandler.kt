package beverc.compiler.handlers

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.util.dumpKotlinLike
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.backend.handlers.AbstractIrHandler
import org.jetbrains.kotlin.test.backend.handlers.IrTextDumpHandler.Companion.groupWithTestFiles
import org.jetbrains.kotlin.test.backend.ir.IrBackendInput
import org.jetbrains.kotlin.test.model.BackendKind
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.utils.MultiModuleInfoDumper
import org.jetbrains.kotlin.test.utils.withExtension

/**
 * Dumps what the beverc plugin generated into `*.generated.txt`: the `beverc.internal.decode*(...)` calls it lowered
 * `template(...)` and `shape(...)` to, one per call site. The stock `DUMP_IR` prints the whole test file, with each
 * model as a single escaped string; here each model is decoded and rendered as Kotlin-like source (see
 * [KotlinLikeModelRenderer]):
 *
 *     // box(): decodeFunctionTemplate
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
    val expectedFile = testServices.moduleStructure.originalTestDataFiles.first().withExtension(DUMP_EXTENSION)
    val dump = if (dumper.isEmpty()) null else dumper.generateResultingDump()
    assertions.checkGeneratedDump(expectedFile, dump, someAssertionWasFailed)
  }

  companion object {
    const val DUMP_EXTENSION = "generated.txt"
  }
}

private val INTRINSICS_PACKAGE = FqName("beverc.internal")

/** Each `beverc.internal.decode*` call in this file, rendered with the declaration it is in and its decoded model. */
private fun IrFile.loweredIntrinsics(): List<String> = buildList {
  val owners = ArrayDeque<IrDeclarationWithName>()
  acceptChildrenVoid(object : IrVisitorVoid() {
    override fun visitElement(element: IrElement) {
      // Lambdas and local variables are not owners: a call inside one is reported for the declaration around it.
      val owner = when (element) {
        is IrFunction -> element.takeIf { it.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA }
        is IrProperty, is IrClass -> element as IrDeclarationWithName
        else -> null
      }
      if (owner != null) owners.addLast(owner)
      if (element is IrCall) element.renderIfLowered(owners.lastOrNull())?.let(::add)
      element.acceptChildrenVoid(this)
      if (owner != null) owners.removeLast()
    }
  })
}

/** The call and its model, if this is a call of a `decode*` intrinsic with the constant parts the plugin builds. */
private fun IrCall.renderIfLowered(owner: IrDeclarationWithName?): String? {
  val callee = symbol.owner
  val name = callee.name.asString()
  if (callee.kotlinFqName.parent() != INTRINSICS_PACKAGE || name !in KotlinLikeModelRenderer.INTRINSICS) return null
  val parts = (arguments.lastOrNull() as? IrVararg)?.elements ?: return null
  val encoded = parts.map { part -> (part as? IrConst)?.value as? String ?: return null }.joinToString("")
  // The values a template lambda captured, passed alongside its model.
  val captured = if (arguments.size > 1) "(captured = ${arguments.first()!!.dumpKotlinLike().trim()})" else ""
  val location = owner?.let { if (it is IrFunction) "${it.qualifiedName}()" else it.qualifiedName } ?: "<file>"
  val model = KotlinLikeModelRenderer.renderIntrinsic(name, encoded)
  return "// $location: $name$captured\n$model\n"
}

/** `Outer.Inner.name`: the names of the declarations around this one in its file, without the package. */
private val IrDeclarationWithName.qualifiedName: String
  get() = generateSequence(this) { it.parent as? IrDeclarationWithName }.toList().asReversed()
    .joinToString(".") { it.name.asString() }
