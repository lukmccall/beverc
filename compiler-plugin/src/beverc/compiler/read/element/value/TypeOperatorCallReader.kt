package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall

/** `x as T`, `x is T`, implicit casts and coercions. */
internal data object TypeOperatorCallReader : ElementReader<IrTypeOperatorCall>(IrTypeOperatorCall::class.java) {
  override fun read(element: IrTypeOperatorCall, context: ReadContext): TExpr.TypeOperator {
    return TExpr.TypeOperator(
      operator = element.operator.name,
      typeOperand = context.type(element.typeOperand, element),
      argument = context.expr(element.argument),
      type = context.type(element.type, element),
    )
  }
}
