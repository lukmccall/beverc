package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

internal data object SetValueReader : ElementReader<IrSetValue>(IrSetValue::class.java) {
  override fun read(element: IrSetValue, context: ReadContext) = TExpr.SetValue(
    context.ref(element.symbol, element), context.expr(element.value), element.origin?.debugName,
  )
}
