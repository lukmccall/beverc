package beverc.compiler.read.element.value

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.expressions.*

internal data object GetFieldReader : ElementReader<IrGetField>(IrGetField::class.java) {
  override fun read(element: IrGetField, context: ReadContext): TExpr {
    val field = element.symbol.owner
    val owner = field.parent as? IrClass ?: fail(element, "field access outside of a class")
    checkAvailableInTarget(owner, element)
    return TExpr.GetField(
      context.classId(owner, element), field.name.asString(), element.receiver?.let(context::expr),
      context.type(element.type, element),
    )
  }
}
