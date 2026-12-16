package beverc.compiler.read.element.value

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.expressions.IrGetField

internal data object GetFieldReader : ElementReader<IrGetField>(IrGetField::class.java) {
  override fun read(element: IrGetField, context: ReadContext): TExpr {
    val field = element.symbol.owner
    val owner = field.parent as? IrClass
      ?: fail(element, "field access outside of a class")

    checkAvailableInTarget(owner, element)

    val receiver = element.receiver?.let(context::expr)

    return TExpr.GetField(
      classId = context.classId(owner, element),
      fieldName = field.name.asString(),
      receiver = receiver,
      type = context.type(element.type, element),
    )
  }
}
