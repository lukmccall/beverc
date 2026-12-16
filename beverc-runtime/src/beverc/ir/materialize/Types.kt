package beverc.ir.materialize

import beverc.internal.toVariance
import beverc.model.TType
import beverc.model.TTypeArgument
import beverc.plugin.selection.findClassByName
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.impl.IrStarProjectionImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWithArguments
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.name.ClassId

internal fun MaterializeContext.type(model: TType): IrType {
  val base: IrType = when (model) {
    is TType.Class ->
      classSymbol(model.classId)
        .typeWithArguments(model.arguments.map(::typeArgument))

    is TType.TypeParameter ->
      targetFunction
        ?.typeParameters
        ?.getOrNull(model.index)
        ?.defaultType
        ?: fail("unknown type parameter #${model.index}")

    is TType.This ->
      ownerClass
        ?.defaultType
        ?: fail("`This` can only be used in functions declared in a class")

    is TType.Named ->
      namedClass(model.fqName)
        .typeWithArguments(model.arguments.map(::typeArgument))

    // A value of a target-only class whose precise type is not known statically.
    is TType.Dynamic -> builtIns.anyNType

  }

  return if (model.isNullable) {
    base.makeNullable()
  } else {
    base
  }
}

private fun MaterializeContext.typeArgument(argument: TTypeArgument): IrTypeArgument {
  return when (argument) {
    TTypeArgument.Star -> IrStarProjectionImpl

    is TTypeArgument.Projection ->
      makeTypeProjection(
        type = type(argument.type),
        variance = argument.variance.toVariance()
      )
  }
}

/** Conservative class-level check (type arguments and type parameters are not checked). */
internal fun isAssignable(from: IrType, to: IrType): Boolean {
  val toClass = to.classOrNull
    ?: return true

  if (from.isNothing()) {
    return true
  }

  // `null` fits only where null is allowed.
  if (from.isNullableNothing()) {
    return to.isMarkedNullable()
  }

  if (from.isMarkedNullable() && !to.isMarkedNullable()) {
    return false
  }

  val fromClass = from.classOrNull
    ?: return true

  return fromClass == toClass || from.isSubtypeOfClass(toClass)
}

/** Use full subtyping, including generic arguments, before removing a cast. */
internal fun MaterializeContext.isStaticUpcast(from: IrType, to: IrType): Boolean {
  if (to.classOrNull == null || from.classOrNull == null) {
    return false
  }

  return from.isSubtypeOf(to, typeSystem)
}

internal fun MaterializeContext.classSymbol(classId: String): IrClassSymbol {
  return symbols
    .getOrPutClass(classId) {
      finder
        .findClass(ClassId.fromString(classId))
        ?: fail("class $classId is not available in this compilation (is the library declaring it on the classpath?)")
    }
}

internal fun MaterializeContext.namedClass(fqName: String): IrClassSymbol {
  return findNamedClass(fqName) ?: fail("class '$fqName' is not available in this compilation")
}

internal fun MaterializeContext.findNamedClass(fqName: String): IrClassSymbol? {
  return symbols.getOrPutNamedClass(fqName) { finder.findClassByName(fqName) }
}
