package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** `"a $b c"`. */
internal data object StringConcatenationReader :
  ElementReader<IrStringConcatenation>(IrStringConcatenation::class.java) {
  override fun read(element: IrStringConcatenation, context: ReadContext) =
    TExpr.StringConcat(element.arguments.map(context::expr), context.type(element.type, element))
}
