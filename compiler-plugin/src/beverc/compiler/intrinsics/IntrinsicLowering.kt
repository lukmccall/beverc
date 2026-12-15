package beverc.compiler.intrinsics

import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/** Rewrites the calls of the [Intrinsic]s in the file of [context], and checks the references to them. */
internal class IntrinsicLowering(private val context: IntrinsicContext) : IrElementTransformerVoid() {
  override fun visitCall(expression: IrCall): IrExpression {
    expression.transformChildrenVoid(this)

    val callee = expression.symbol.owner
    return Intrinsic.of(callee)
      ?.lower(expression, callee, context)
      ?: expression
  }

  override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
    val target = expression.symbol.owner as? IrSimpleFunction
    if (target != null) {
      Intrinsic.of(target)
        ?.checkReference(expression, target, context)
    }

    return super.visitFunctionReference(expression)
  }

  override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
    val target = expression.reflectionTargetSymbol?.owner as? IrSimpleFunction
    if (target != null) {
      Intrinsic.of(target)
        ?.checkReference(expression, target, context)
    }

    return super.visitRichFunctionReference(expression)
  }
}
