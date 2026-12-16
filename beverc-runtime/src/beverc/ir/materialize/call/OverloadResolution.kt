package beverc.ir.materialize.call

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.isAssignable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.substitute

/** Arguments follow the callee's parameter order. A null slot uses the default argument. */
private class ResolvedCall(
  val target: IrFunction,
  val arguments: Array<IrExpression?>,
  val substitution: Map<IrTypeParameterSymbol, IrType>,
  val exact: Boolean,
)

/** Select the only applicable overload, preferring an exact match when several overloads fit. */
internal fun MaterializeContext.resolveCall(
  description: String,
  candidates: List<IrFunction>,
  args: CallArguments,
): IrExpression {
  val applicable = candidates.mapNotNull { tryResolve(it, args) }
  if (applicable.isEmpty()) {
    val receiver = args.extension?.let { " with extension receiver ${it.type.render()}" }.orEmpty()
    val signatures = candidates.map { candidate ->
      candidate.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }
        .map { "${it.name}: ${it.type.render()}" }
    }
    fail("no '$description' accepting (${args.render()})$receiver; candidates: $signatures")
  }
  val chosen = applicable.singleOrNull()
    ?: applicable.singleOrNull { it.exact }
    ?: fail("ambiguous call of '$description' with (${args.render()})")

  val owner = chosen.target.parent as? IrClass
  if (owner != null) {
    val what = if (chosen.target is IrConstructor) "constructor of '$description'" else "'$description'"
    checkAccessible(chosen.target, owner, what)
  }
  return chosen.buildCall()
}

/** Match parameters and infer types before checking the arguments against the substituted signature. */
private fun MaterializeContext.tryResolve(target: IrFunction, args: CallArguments): ResolvedCall? {
  val matched = args.matchParameters(target) ?: return null
  val bindings = inferTypes(target, args, matched) ?: return null
  var exact = true
  for ((index, parameter) in target.parameters.withIndex()) {
    if (parameter.kind == IrParameterKind.DispatchReceiver) continue
    val argument = matched.values[index] ?: continue
    val expectedType = parameter.type.substitute(bindings)
    if (!isAssignable(argument.type, expectedType)) return null
    if (argument.type.classOrNull != expectedType.classOrNull) exact = false
  }
  matched.varargParameter?.let { parameter ->
    val elementType = parameter.varargElementType!!.substitute(bindings)
    if (matched.varargElements.any { !isAssignable(it.type, elementType) }) return null
    matched.values[parameter.indexInParameters] = IrVarargImpl(
      startOffset = SYNTHETIC_OFFSET,
      endOffset = SYNTHETIC_OFFSET,
      type = parameter.type.substitute(bindings),
      varargElementType = elementType,
      elements = matched.varargElements,
    )
  }
  return ResolvedCall(target, matched.values, bindings, exact)
}

private fun ResolvedCall.buildCall(): IrExpression {
  val ownArguments = target.typeParameters.map { substitution.getValue(it.symbol) }
  val classArguments = if (target is IrConstructor) {
    target.constructedClass.typeParameters.map { substitution.getValue(it.symbol) }
  } else emptyList()

  val call = when (target) {
    is IrConstructor -> IrConstructorCallImpl(
      startOffset = SYNTHETIC_OFFSET,
      endOffset = SYNTHETIC_OFFSET,
      type = target.constructedClass.symbol.typeWith(classArguments),
      symbol = target.symbol,
      typeArgumentsCount = classArguments.size + ownArguments.size,
      constructorTypeArgumentsCount = ownArguments.size,
    )
    is IrSimpleFunction -> IrCallImpl(
      startOffset = SYNTHETIC_OFFSET,
      endOffset = SYNTHETIC_OFFSET,
      type = target.returnType.substitute(substitution),
      symbol = target.symbol,
      typeArgumentsCount = ownArguments.size,
    )
  }
  (classArguments + ownArguments).forEachIndexed { index, type -> call.typeArguments[index] = type }
  arguments.forEachIndexed { index, argument -> call.arguments[index] = argument }
  return call
}
