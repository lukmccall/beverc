package beverc.compiler.intrinsics

import beverc.compiler.BevercNames
import beverc.compiler.bake.ModelBaker
import beverc.compiler.read.CapturedModels
import beverc.model.ModelNode
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name

/** What the lowering of all files of a module shares: the models read from the module and the baker. */
internal class IntrinsicContext(val plugin: IrPluginContext, val models: CapturedModels) {
  val baker = ModelBaker(plugin)

  /** `beverc.internal.bindLambdaTemplate`: binds the values a template lambda captured. */
  val bindLambdaTemplate: IrSimpleFunctionSymbol by lazy {
    plugin.finderForBuiltins()
      .findFunctions(CallableId(BevercNames.INTERNAL_PACKAGE, Name.identifier(BevercNames.BIND_LAMBDA_NAME)))
      .singleOrNull()
      ?: error("beverc-runtime is not on the classpath: ${BevercNames.INTERNAL_PACKAGE}.${BevercNames.BIND_LAMBDA_NAME}")
  }
}

/** Rewrites the calls of the [Intrinsic]s in one [file]. */
internal class IntrinsicLowering(val file: IrFile, val context: IntrinsicContext) : IrElementTransformerVoid() {
  val plugin: IrPluginContext get() = context.plugin
  val models: CapturedModels get() = context.models

  /** Reports a diagnostic at [element]. */
  fun at(element: IrElement) = plugin.diagnosticReporter.at(element, file)

  /** A call that constructs [model], in place of [call]. */
  fun bake(model: ModelNode, call: IrCall): IrCall = context.baker.bake(file, model, call.startOffset, call.endOffset)

  override fun visitCall(expression: IrCall): IrExpression {
    expression.transformChildrenVoid(this)
    val callee = expression.symbol.owner
    val intrinsic = Intrinsic.ALL.firstOrNull { it.isCalledBy(callee) } ?: return expression
    return with(intrinsic) { lower(expression, callee) }
  }

  override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
    checkReference(expression, expression.symbol.owner as? IrSimpleFunction)
    return super.visitFunctionReference(expression)
  }

  override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
    checkReference(expression, expression.reflectionTargetSymbol?.owner as? IrSimpleFunction)
    return super.visitRichFunctionReference(expression)
  }

  private fun checkReference(reference: IrExpression, target: IrSimpleFunction?) {
    if (target == null) return
    val intrinsic = Intrinsic.ALL.firstOrNull { it.isCalledBy(target) } ?: return
    with(intrinsic) { checkReference(reference, target) }
  }
}
