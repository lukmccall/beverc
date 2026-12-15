package beverc.ir.materialize

import beverc.ir.IrSignatures
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.name.ClassId

private const val O = SYNTHETIC_OFFSET

/** A call of a function by its callable id and signature. `!const` and `const == const` are folded. */
internal data object CallMaterializer : ExprMaterializer<TExpr.Call>(TExpr.Call::class.java) {
  override fun materialize(node: TExpr.Call, context: MaterializeContext): IrExpression {
    val builtIns = context.builtIns
    val symbol = context.environment.callable(node.callee)
    if (symbol == builtIns.booleanNotSymbol || symbol == builtIns.eqeqSymbol) {
      val arguments = node.arguments.map { it?.let(context::expr) }
      foldConstantCall(symbol, arguments, context)?.let { return it }
      return IrCallImpl(
        O, O, context.type(node.type), symbol, typeArgumentsCount = 0, origin = context.origin(node.origin),
      ).apply {
        arguments.forEachIndexed { i, arg -> this.arguments[i] = arg }
      }
    }
    return IrCallImpl(
      O, O, context.type(node.type), symbol, typeArgumentsCount = node.typeArguments.size,
      origin = context.origin(node.origin),
    ).apply {
      node.typeArguments.forEachIndexed { i, arg -> typeArguments[i] = context.type(arg) }
      if (arguments.size != node.arguments.size) {
        context.fail("call of ${symbol.owner.name} expects ${arguments.size} arguments, template has ${node.arguments.size}")
      }
      node.arguments.forEachIndexed { i, arg -> arguments[i] = arg?.let(context::expr) }
    }
  }

  /** Folds `!const` and `const == const`, so compile-time conditions compose. */
  private fun foldConstantCall(
    symbol: IrSimpleFunctionSymbol,
    arguments: List<IrExpression?>,
    context: MaterializeContext,
  ): IrExpression? {
    val builtIns = context.builtIns
    val constants = arguments.map { (it as? IrConst)?.value ?: return null }
    return when {
      symbol == builtIns.booleanNotSymbol ->
        IrConstImpl.boolean(O, O, builtIns.booleanType, !(constants.single() as Boolean))
      symbol == builtIns.eqeqSymbol && constants.size == 2 ->
        IrConstImpl.boolean(O, O, builtIns.booleanType, constants[0] == constants[1])
      else -> null
    }
  }
}

/** A constructor call by class id and signature. */
internal data object ConstructorCallMaterializer :
  ExprMaterializer<TExpr.ConstructorCall>(TExpr.ConstructorCall::class.java) {
  override fun materialize(node: TExpr.ConstructorCall, context: MaterializeContext): IrExpression {
    val candidates = context.environment.finder.findConstructors(ClassId.fromString(node.classId))
    val symbol = candidates.firstOrNull { IrSignatures.of(it.owner) == node.signature }
      ?: context.fail("cannot resolve constructor of ${node.classId} with signature ${node.signature}")
    return IrConstructorCallImpl(
      O, O, context.type(node.type), symbol,
      typeArgumentsCount = node.typeArguments.size,
      constructorTypeArgumentsCount = node.constructorTypeArgumentsCount,
      origin = context.origin(node.origin),
    ).apply {
      node.typeArguments.forEachIndexed { i, arg -> typeArguments[i] = context.type(arg) }
      node.arguments.forEachIndexed { i, arg -> arguments[i] = arg?.let(context::expr) }
    }
  }
}
