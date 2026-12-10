package beverc.compiler.read.element.value

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.util.parentAsClass

internal data object GetEnumValueReader : ElementReader<IrGetEnumValue>(IrGetEnumValue::class.java) {
  override fun read(element: IrGetEnumValue, context: ReadContext): TExpr {
    val enumClass = element.symbol.owner.parentAsClass
    checkAvailableInTarget(enumClass, element)
    return TExpr.GetEnumEntry(
      context.classId(enumClass, element), element.symbol.owner.name.asString(), context.type(element.type, element),
    )
  }
}
