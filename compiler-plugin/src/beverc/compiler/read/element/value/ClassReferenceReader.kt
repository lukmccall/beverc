package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** `X::class`. */
internal data object ClassReferenceReader : ElementReader<IrClassReference>(IrClassReference::class.java) {
  override fun read(element: IrClassReference, context: ReadContext) =
    TExpr.ClassReference(context.type(element.classType, element), context.type(element.type, element))
}
