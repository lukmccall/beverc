package beverc.compiler.intrinsics

import beverc.compiler.BevercNames
import beverc.compiler.bake.ModelBaker
import beverc.compiler.read.CapturedModels
import beverc.model.ModelNode
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name

/**
 * What an [Intrinsic] lowers with in one [file]: the models read from the module, the [baker] the module's files share,
 * and the diagnostics of the file.
 */
internal class IntrinsicContext(
  val plugin: IrPluginContext,
  val models: CapturedModels,
  private val baker: ModelBaker,
  val file: IrFile,
) {
  /**
   * Reports a diagnostic at [element].
   *
   * The return type is left to inference: it is `KtDiagnosticReporterWithContext.DiagnosticContextImpl` before
   * Kotlin 2.4 and `IrDiagnosticReporter.IrDiagnosticContext` from 2.4 on, with the same `report` overloads.
   */
  fun at(element: IrElement) = plugin.diagnosticReporter.at(element, file)

  /** A call that constructs [model], in place of [call]. */
  fun bake(model: ModelNode, call: IrCall): IrCall {
    return baker.bake(
      file = file,
      model = model,
      startOffset = call.startOffset,
      endOffset = call.endOffset
    )
  }

  /** `beverc.internal.bindLambdaTemplate`: binds the values a template lambda captured. */
  val bindLambdaTemplate: IrSimpleFunctionSymbol by lazy {
    val bindFunctionId = CallableId(
      packageName = BevercNames.INTERNAL_PACKAGE,
      callableName = Name.identifier(BevercNames.BIND_LAMBDA_NAME)
    )

    plugin
      .finderForBuiltins()
      .findFunctions(bindFunctionId)
      .singleOrNull()
      ?: error("beverc-runtime is not on the classpath: ${BevercNames.INTERNAL_PACKAGE}.${BevercNames.BIND_LAMBDA_NAME}")
  }
}
