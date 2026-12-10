package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** The arguments of a vararg parameter; `*array` becomes a [TExpr.Spread]. */
internal data object VarargReader : ElementReader<IrVararg>(IrVararg::class.java) {
  override fun read(element: IrVararg, context: ReadContext) = TExpr.Vararg(
    element.elements.map {
      when (it) {
        is IrSpreadElement -> TExpr.Spread(context.expr(it.expression))
        is IrExpression -> context.expr(it)
        else -> fail(element, "vararg element ${it::class.simpleName}")
      }
    },
    context.type(element.varargElementType, element),
    context.type(element.type, element),
  )
}
