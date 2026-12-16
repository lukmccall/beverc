package beverc.ir.materialize.call

import beverc.ir.IrTypeRef
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.starProjectedType
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

internal fun MaterializeContext.coerce(node: TExpr.Dynamic): IrExpression {
  val target = spliceOf<IrTypeRef>(node.name, "TypeRef").type
  val value = expr(node.receiver!!)
  if (value.type.classOrNull == target.classOrNull && value.type.isMarkedNullable() == target.isMarkedNullable()) {
    return value
  }
  return IrTypeOperatorCallImpl(OFFSET, OFFSET, target, IrTypeOperator.CAST, target, value)
}

/**
 * Class literals cannot name type parameters, so use stars for types that contain them.
 * Keep concrete arguments because they affect the JVM class of arrays such as `Array<String>`.
 */
internal fun MaterializeContext.javaClassOf(node: TExpr.Dynamic): IrExpression {
  val type = spliceOf<IrTypeRef>(node.name, "TypeRef").type
  val symbol = type.classOrNull ?: fail("cannot take a class literal of ${type.render()}")
  val literalType = if (type.mentionsTypeParameter()) symbol.starProjectedType else type
  val reference = IrClassReferenceImpl(OFFSET, OFFSET, builtIns.kClassClass.typeWith(literalType), symbol, literalType)
  val getter = finder.findProperties(CallableId(FqName("kotlin.jvm"), Name.identifier("java")))
    .mapNotNull { it.owner.getter }
    .firstOrNull { getter ->
      getter.parameters.any {
        it.kind == IrParameterKind.ExtensionReceiver && it.type.classOrNull == builtIns.kClassClass
      }
    }
    ?: fail("kotlin.jvm.java is not available")
  val returnType = getter.returnType.substitute(mapOf(getter.typeParameters.single().symbol to literalType))
  return IrCallImpl(OFFSET, OFFSET, returnType, getter.symbol, typeArgumentsCount = 1).apply {
    typeArguments[0] = literalType
    arguments[0] = reference
  }
}

private fun IrType.mentionsTypeParameter(): Boolean {
  if (classifierOrNull is IrTypeParameterSymbol) return true
  if (this !is IrSimpleType) return false
  return arguments.any { it is IrTypeProjection && it.type.mentionsTypeParameter() }
}
