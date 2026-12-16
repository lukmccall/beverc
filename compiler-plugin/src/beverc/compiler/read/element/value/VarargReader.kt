package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrVararg

/** The arguments of a vararg parameter; `*array` becomes a [TExpr.Spread]. */
internal data object VarargReader : ElementReader<IrVararg>(IrVararg::class.java) {
  override fun read(element: IrVararg, context: ReadContext): TExpr.Vararg {
    val elements = element.elements.map {
      when (it) {
        is IrSpreadElement -> TExpr.Spread(context.expr(it.expression))
        is IrExpression -> context.expr(it)
        else -> fail(element, "vararg element ${it::class.simpleName}")
      }
    }

    return TExpr.Vararg(
      elements = elements,
      elementType = context.type(element.varargElementType, element),
      type = context.type(element.type, element),
    )
  }
}
