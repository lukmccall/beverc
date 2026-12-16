package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.*

internal data object SetValueReader : ElementReader<IrSetValue>(IrSetValue::class.java) {
  override fun read(element: IrSetValue, context: ReadContext): TExpr.SetValue {
    return TExpr.SetValue(
      ref = context.ref(element.symbol, element),
      value = context.expr(element.value),
      origin = element.origin?.debugName,
    )
  }
}
