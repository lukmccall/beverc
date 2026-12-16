package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrGetValue

internal data object GetValueReader : ElementReader<IrGetValue>(IrGetValue::class.java) {
  override fun read(element: IrGetValue, context: ReadContext): TExpr.GetValue {
    val ref = context.ref(element.symbol, element)
    return TExpr.GetValue(ref)
  }
}
