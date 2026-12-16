package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.*

internal data object ThrowReader : ElementReader<IrThrow>(IrThrow::class.java) {
  override fun read(element: IrThrow, context: ReadContext): TExpr.Throw {
    return TExpr.Throw(value = context.expr(element.value))
  }
}
