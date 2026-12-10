package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

internal data object GetValueReader : ElementReader<IrGetValue>(IrGetValue::class.java) {
  override fun read(element: IrGetValue, context: ReadContext) = TExpr.GetValue(context.ref(element.symbol, element))
}
