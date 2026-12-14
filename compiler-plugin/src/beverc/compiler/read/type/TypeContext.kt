package beverc.compiler.read.type

import beverc.compiler.read.type.TypeReader.Companion.readType
import beverc.compiler.read.variance
import beverc.model.TType
import beverc.model.TTypeArgument
import beverc.model.TTypeParameter
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.isNullableAny

/**
 * Where a [TypeReader] reads: the type parameters in scope, which [TType.TypeParameter] refers to by index, and the
 * declaration that declares them ([owner], for messages). A template and a shape each have one.
 */
internal class TypeContext(
  private val typeParameters: List<IrTypeParameter>,
  val owner: String
) {
  /** The model of [type], used at [at]. */
  fun type(type: IrType, at: IrElement): TType {
    return readType(type, at, this)
  }

  fun typeArgument(argument: IrTypeArgument, at: IrElement): TTypeArgument {
    return when (argument) {
      is IrStarProjection -> TTypeArgument.Star
      is IrTypeProjection -> TTypeArgument.Projection(variance(argument.variance), type(argument.type, at))
    }
  }

  /** The index of [parameter] in scope, or `null` when another declaration declares it. */
  fun indexOf(parameter: IrTypeParameter): Int? {
    return typeParameters.indexOf(parameter).takeIf { it >= 0 }
  }

  /** The declaration of [parameter], one of the type parameters in scope. */
  fun typeParameter(parameter: IrTypeParameter): TTypeParameter {
    return TTypeParameter(
      name = parameter.name.asString(),
      variance = variance(parameter.variance),
      isReified = parameter.isReified,
      // The implicit `Any?` bound is the default for generated type parameters too.
      bounds = parameter.superTypes.filterNot { it.isNullableAny() }.map { type(it, parameter) },
    )
  }
}
