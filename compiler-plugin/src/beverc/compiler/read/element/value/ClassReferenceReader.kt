package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrClassReference

/** `X::class`. */
internal data object ClassReferenceReader : ElementReader<IrClassReference>(IrClassReference::class.java) {
  override fun read(element: IrClassReference, context: ReadContext): TExpr.ClassReference {
    return TExpr.ClassReference(
      classType = context.type(element.classType, element),
      type = context.type(element.type, element)
    )
  }
}
