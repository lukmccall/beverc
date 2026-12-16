package beverc.ir.materialize.call

import beverc.ir.IrSignatures
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.type
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.name.ClassId

/** A call of a function by its callable id and signature. */
internal fun MaterializeContext.materializeCall(node: TExpr.Call): IrExpression {
  val symbol = callable(node.callee)
  val call = IrCallImpl(
    startOffset = SYNTHETIC_OFFSET,
    endOffset = SYNTHETIC_OFFSET,
    type = type(node.type),
    symbol = symbol,
    typeArgumentsCount = node.typeArguments.size,
    origin = origin(node.origin),
  )
  call.fillArguments(node.typeArguments, node.arguments, this)
  return foldConstantCall(call) ?: call
}

/** A constructor call by class id and signature. */
internal fun MaterializeContext.materializeConstructorCall(node: TExpr.ConstructorCall): IrExpression {
  val candidates = finder.findConstructors(ClassId.fromString(node.classId))
  val symbol = candidates.firstOrNull { IrSignatures.of(it.owner) == node.signature }
    ?: fail("cannot resolve constructor of ${node.classId} with signature ${node.signature}")
  val call = IrConstructorCallImpl(
    startOffset = SYNTHETIC_OFFSET,
    endOffset = SYNTHETIC_OFFSET,
    type = type(node.type),
    symbol = symbol,
    typeArgumentsCount = node.typeArguments.size,
    constructorTypeArgumentsCount = node.constructorTypeArgumentsCount,
    origin = origin(node.origin),
  )
  call.fillArguments(node.typeArguments, node.arguments, this)
  return call
}

/** Calls captured by signature already include a slot for each receiver and omitted default argument. */
private fun IrFunctionAccessExpression.fillArguments(
  types: List<TType>,
  values: List<TExpr?>,
  context: MaterializeContext,
) {
  if (arguments.size != values.size) {
    context.fail("call of ${symbol.owner.name} expects ${arguments.size} arguments, template has ${values.size}")
  }
  types.forEachIndexed { index, type -> typeArguments[index] = context.type(type) }
  values.forEachIndexed { index, value -> arguments[index] = value?.let(context::expr) }
}

/** Folds `!const` and `const == const` so compile-time conditions compose. */
private fun MaterializeContext.foldConstantCall(call: IrCall): IrExpression? {
  val result = when (call.symbol) {
    builtIns.booleanNotSymbol -> {
      val operand = (call.arguments.single() as? IrConst)?.value as? Boolean ?: return null
      !operand
    }
    builtIns.eqeqSymbol -> {
      val left = (call.arguments[0] as? IrConst)?.value ?: return null
      val right = (call.arguments[1] as? IrConst)?.value ?: return null
      left == right
    }
    else -> return null
  }
  return IrConstImpl.boolean(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, builtIns.booleanType, result)
}
