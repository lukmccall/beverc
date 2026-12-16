package beverc.ir.materialize.call

import beverc.ir.IrTypeRef
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.type
import beverc.ir.materialize.value.constantString
import beverc.model.TDynamicOp
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrSpreadElementImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.isNullableAny
import org.jetbrains.kotlin.ir.util.hasDefaultValue
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** Expands lists and parameter loops before matching arguments to the callee's parameters. */
internal fun MaterializeContext.callArguments(
  node: TExpr.Dynamic,
  member: Boolean = false,
): CallArguments {
  // The receiver of a member is its dispatch receiver. A top-level extension only has an extension receiver.
  val receiver = node.receiver?.let(::expr)
  val dispatch = if (member) receiver else null
  val extension = if (member) node.extensionReceiver?.let(::expr) else receiver

  // Keep the materialization order of a by-name call. Positional values come before named and type arguments.
  val positional = mutableListOf<IrExpression>()
  val named = mutableListOf<TExpr.NamedArgument>()
  val typeRefs = mutableListOf<TExpr>()
  for (argument in node.arguments) {
    when (argument) {
      is TExpr.MapParameters -> positional += mapParameters(argument)
      is TExpr.NamedArgument -> named += argument
      is TExpr.TypeArguments -> typeRefs += argument.types
      else -> {
        val spread = argument.listSpread()
        if (spread == null) positional += expr(argument) else positional += spreadExpressions(spread)
      }
    }
  }
  val namedValues = named.map { constantString(it.name) to expr(it.value) }
  val expected = if (node.type is TType.Dynamic) null else type(node.type)
  return CallArguments(
    dispatch = dispatch,
    extension = extension,
    positional = positional,
    named = namedValues,
    explicitTypeArguments = node.typeArguments.map(::type) + typeRefs.map { spliceOf<IrTypeRef>(it, "TypeRef").type },
    expectedType = expected?.takeUnless { it.isAny() || it.isNullableAny() },
  )
}

/** A by-name call stores the list directly. An ordinary vararg keeps its spread node. */
private fun TExpr.listSpread(): TExpr.Dynamic? {
  val value = if (this is TExpr.Spread) expression else this
  return (value as? TExpr.Dynamic)?.takeIf { it.op == TDynamicOp.LIST_SPREAD }
}

/** Expand `*list.spread()` into individual elements and keep ordinary Kotlin spreads intact. */
internal fun MaterializeContext.materializeVararg(node: TExpr.Vararg): IrExpression = IrVarargImpl(
  OFFSET, OFFSET, type(node.type), type(node.elementType),
  elements = buildList {
    for (element in node.elements) {
      if (element !is TExpr.Spread) {
        add(expr(element))
        continue
      }
      val spread = element.listSpread()
      if (spread == null) add(IrSpreadElementImpl(OFFSET, OFFSET, expr(element.expression)))
      else addAll(spreadExpressions(spread))
    }
  },
)

/** Arguments of a by-name call or function reference, before overload resolution. */
internal class CallArguments(
  val dispatch: IrExpression? = null,
  val extension: IrExpression? = null,
  val positional: List<IrExpression> = emptyList(),
  val named: List<Pair<String, IrExpression>> = emptyList(),
  val explicitTypeArguments: List<IrType> = emptyList(),
  val expectedType: IrType? = null,
) {
  fun render(): String = buildList {
    if (explicitTypeArguments.isNotEmpty()) {
      add(explicitTypeArguments.joinToString(", ", "<", ">") { it.render() })
    }
    positional.mapTo(this) { it.type.render() }
    named.mapTo(this) { (name, value) -> "$name = ${value.type.render()}" }
  }.joinToString()
}

/** A slot per parameter. Loose vararg elements need the inferred element type before we can build their array. */
internal class MatchedArguments(
  val values: Array<IrExpression?>,
  val varargParameter: IrValueParameter?,
  val varargElements: List<IrExpression>,
)

/** A mismatch discards this overload. Another candidate may still accept the same arguments. */
internal fun CallArguments.matchParameters(target: IrFunction): MatchedArguments? {
  val parameters = target.parameters
  if (parameters.any { it.kind == IrParameterKind.Context }) return null
  val assigned = arrayOfNulls<IrExpression>(parameters.size)
  val extensionParameter = parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
  if (extensionParameter != null) {
    assigned[extensionParameter.indexInParameters] = extension ?: return null
  } else if (extension != null) {
    return null
  }
  target.dispatchReceiverParameter?.let { assigned[it.indexInParameters] = dispatch ?: return null }

  val regular = parameters.filter { it.kind == IrParameterKind.Regular }
  var varargParameter: IrValueParameter? = null
  var varargElements = emptyList<IrExpression>()
  for ((index, argument) in positional.withIndex()) {
    val parameter = regular.getOrNull(index) ?: return null
    // A mirror can provide a complete IrVararg. Otherwise the vararg consumes the remaining positional values.
    if (parameter.varargElementType != null && argument !is IrVararg) {
      varargParameter = parameter
      varargElements = positional.subList(index, positional.size)
      break
    }
    assigned[parameter.indexInParameters] = argument
  }

  for ((name, argument) in named) {
    val parameter = regular.firstOrNull { it.name.asString() == name } ?: return null
    val index = parameter.indexInParameters
    if (assigned[index] != null || parameter == varargParameter) return null
    assigned[index] = argument
  }

  for (parameter in regular) {
    if (assigned[parameter.indexInParameters] != null || parameter.varargElementType != null) continue
    if (!parameter.hasDefaultValue()) return null
  }
  return MatchedArguments(assigned, varargParameter, varargElements)
}
