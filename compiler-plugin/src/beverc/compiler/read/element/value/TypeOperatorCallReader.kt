package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** `x as T`, `x is T`, implicit casts and coercions. */
internal data object TypeOperatorCallReader : ElementReader<IrTypeOperatorCall>(IrTypeOperatorCall::class.java) {
  override fun read(element: IrTypeOperatorCall, context: ReadContext) = TExpr.TypeOperator(
    element.operator.name, context.type(element.typeOperand, element), context.expr(element.argument),
    context.type(element.type, element),
  )
}
