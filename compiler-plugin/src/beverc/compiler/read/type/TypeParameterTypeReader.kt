package beverc.compiler.read.type

import beverc.compiler.read.fail
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable

/** A type parameter of the template or shape, by its index. */
internal data object TypeParameterTypeReader : TypeReader<IrTypeParameterSymbol>(
  IrTypeParameterSymbol::class.java
) {
  override fun read(type: IrSimpleType, classifier: IrTypeParameterSymbol, at: IrElement, context: TypeContext): TType {
    val index = context.indexOf(classifier.owner)
      ?: fail(at, "type parameter ${classifier.owner.name} that is not declared by ${context.owner}")

    return TType.TypeParameter(index, type.isMarkedNullable())
  }
}
