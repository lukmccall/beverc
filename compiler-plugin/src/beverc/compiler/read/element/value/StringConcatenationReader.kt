package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation

/** `"a $b c"`. */
internal data object StringConcatenationReader :
  ElementReader<IrStringConcatenation>(IrStringConcatenation::class.java) {
  override fun read(element: IrStringConcatenation, context: ReadContext): TExpr.StringConcat {
    val arguments = element.arguments.map(context::expr)

    return TExpr.StringConcat(
      arguments = arguments,
      type = context.type(element.type, element)
    )
  }
}
