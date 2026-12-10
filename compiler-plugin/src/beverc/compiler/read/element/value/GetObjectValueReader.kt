package beverc.compiler.read.element.value

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

internal data object GetObjectValueReader : ElementReader<IrGetObjectValue>(IrGetObjectValue::class.java) {
  override fun read(element: IrGetObjectValue, context: ReadContext): TExpr {
    checkAvailableInTarget(element.symbol.owner, element)
    return TExpr.GetObject(context.classId(element.symbol.owner, element), context.type(element.type, element))
  }
}
