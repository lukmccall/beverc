package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrGetClass

/** `x::class`. */
internal data object GetClassReader : ElementReader<IrGetClass>(IrGetClass::class.java) {
  override fun read(element: IrGetClass, context: ReadContext): TExpr.GetClass {
    return TExpr.GetClass(
      argument = context.expr(element.argument),
      type = context.type(element.type, element)
    )
  }
}
