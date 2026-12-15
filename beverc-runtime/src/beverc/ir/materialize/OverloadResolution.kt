package beverc.ir.materialize

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.hasDefaultValue
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.substitute

/** Arguments of a by-name call, before overload resolution. */
internal class CallArguments(
  val dispatch: IrExpression?,
  val extension: IrExpression?,
  val positional: List<IrExpression>,
  val named: List<Pair<String, IrExpression>>,
  val explicitTypeArguments: List<IrType>,
  val expectedType: IrType?,
) {
  fun render(): String {
    val typeArguments = listOfNotNull(explicitTypeArguments.takeIf { it.isNotEmpty() }?.joinToString(", ", "<", ">") { it.render() })
    return (typeArguments + positional.map { it.type.render() } + named.map { "${it.first} = ${it.second.type.render()}" }).joinToString()
  }
}

/** A chosen callee with an argument (or `null` = default) for each of its parameters and inferred type arguments. */
internal class Resolved(
  val target: IrFunction,
  val arguments: List<IrExpression?>,
  val substitution: Map<IrTypeParameterSymbol, IrType>,
  val exact: Boolean,
)

/** Chooses among [candidates] the one [args] fit, as Kotlin would (an exact match wins over a subtype match). */
internal fun MaterializeEnvironment.resolve(description: String, candidates: List<IrFunction>, args: CallArguments): Resolved {
  val applicable = candidates.mapNotNull { tryResolve(it, args) }
  val chosen = applicable.singleOrNull()
    ?: applicable.singleOrNull { it.exact }
    ?: fail(
      if (applicable.isEmpty()) {
        "no '$description' accepting (${args.render()})" +
            (if (args.extension != null) " with extension receiver ${args.extension.type.render()}" else "") +
            "; candidates: ${candidates.map { c -> c.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }.map { "${it.name}: ${it.type.render()}" } }}"
      } else {
        "ambiguous call of '$description' with (${args.render()})"
      }
    )
  val owner = chosen.target.parent as? IrClass
  if (owner != null) {
    checkAccessible(chosen.target, owner, if (chosen.target is IrConstructor) "constructor of '$description'" else "'$description'")
  }
  return chosen
}

/** The call of the [resolved] function or constructor. */
internal fun build(resolved: Resolved): IrExpression {
  val o = SYNTHETIC_OFFSET
  val target = resolved.target
  val substitution = resolved.substitution
  return when (target) {
    is IrConstructor -> {
      val irClass = target.constructedClass
      val classArguments = irClass.typeParameters.map { substitution.getValue(it.symbol) }
      val ownArguments = target.typeParameters.map { substitution.getValue(it.symbol) }
      IrConstructorCallImpl(
        o, o, irClass.symbol.typeWith(classArguments), target.symbol,
        typeArgumentsCount = classArguments.size + ownArguments.size,
        constructorTypeArgumentsCount = ownArguments.size,
      ).apply {
        (classArguments + ownArguments).forEachIndexed { i, type -> typeArguments[i] = type }
        resolved.arguments.forEachIndexed { i, argument -> arguments[i] = argument }
      }
    }
    is IrSimpleFunction -> IrCallImpl(
      o, o, target.returnType.substitute(substitution), target.symbol, typeArgumentsCount = target.typeParameters.size,
    ).apply {
      target.typeParameters.forEachIndexed { i, parameter -> typeArguments[i] = substitution.getValue(parameter.symbol) }
      resolved.arguments.forEachIndexed { i, argument -> arguments[i] = argument }
    }
  }
}

private fun MaterializeEnvironment.tryResolve(target: IrFunction, args: CallArguments): Resolved? {
  val parameters = target.parameters
  if (parameters.any { it.kind == IrParameterKind.Context }) return null
  val dispatch = parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
  val extension = parameters.indexOfFirst { it.kind == IrParameterKind.ExtensionReceiver }
  if ((extension >= 0) != (args.extension != null)) return null
  if (dispatch >= 0 && args.dispatch == null) return null

  // ---- map arguments to parameters
  val assigned = arrayOfNulls<IrExpression>(parameters.size)
  if (dispatch >= 0) assigned[dispatch] = args.dispatch
  if (extension >= 0) assigned[extension] = args.extension
  val regular = parameters.withIndex().filter { it.value.kind == IrParameterKind.Regular }
  val varargElements = mutableListOf<IrExpression>()
  var varargIndex = -1
  var next = 0
  for (argument in args.positional) {
    val slot = regular.getOrNull(next) ?: return null
    if (slot.value.varargElementType != null && argument is IrVararg && varargElements.isEmpty()) {
      assigned[slot.index] = argument // an already built vararg (e.g. from a mirror call)
      next++
    } else if (slot.value.varargElementType != null) {
      varargIndex = slot.index
      varargElements += argument // the vararg absorbs all remaining positional arguments
    } else {
      assigned[slot.index] = argument
      next++
    }
  }
  for ((argumentName, argument) in args.named) {
    val slot = regular.firstOrNull { it.value.name.asString() == argumentName } ?: return null
    if (assigned[slot.index] != null || slot.index == varargIndex) return null
    assigned[slot.index] = argument
  }
  for ((index, parameter) in regular) {
    if (assigned[index] == null && index != varargIndex && parameter.varargElementType == null && !parameter.hasDefaultValue()) {
      return null
    }
  }

  // ---- infer type arguments
  val ownTypeParameters = target.typeParameters.map { it.symbol }
  val classTypeParameters = when {
    target is IrConstructor -> target.constructedClass.typeParameters.map { it.symbol }
    dispatch >= 0 -> (target.parent as? IrClass)?.typeParameters.orEmpty().map { it.symbol }
    else -> emptyList()
  }
  val variables = (classTypeParameters + ownTypeParameters).toSet()
  val bindings = HashMap<IrTypeParameterSymbol, IrType>()
  if (args.explicitTypeArguments.isNotEmpty()) {
    // As in Kotlin: a function's own type parameters, a constructor's class type parameters (`Box<Int>(1)`).
    val explicitParameters = if (target is IrConstructor) classTypeParameters + ownTypeParameters else ownTypeParameters
    if (args.explicitTypeArguments.size != explicitParameters.size) return null
    explicitParameters.zip(args.explicitTypeArguments).forEach { (p, a) -> bindings[p] = a }
  }
  parameters.forEachIndexed { index, parameter ->
    val argument = assigned[index] ?: return@forEachIndexed
    unify(parameter.type, argument.type, variables, bindings)
  }
  if (varargIndex >= 0) {
    val elementType = parameters[varargIndex].varargElementType!!
    varargElements.forEach { unify(elementType, it.type, variables, bindings) }
  }
  val resultType = if (target is IrConstructor) target.constructedClass.defaultType else target.returnType
  if (args.expectedType != null) unify(resultType, args.expectedType, variables, bindings)
  for (variable in variables) {
    if (variable !in bindings) {
      val bound = variable.owner.superTypes.firstOrNull()?.takeIf { it.classifierOrNull !is IrTypeParameterSymbol }
      bindings[variable] = bound ?: builtIns.anyNType
    }
  }

  // ---- check argument types against the substituted parameter types
  var exact = true
  parameters.forEachIndexed { index, parameter ->
    if (parameter.kind == IrParameterKind.DispatchReceiver) return@forEachIndexed
    val argument = assigned[index] ?: return@forEachIndexed
    val expectedType = parameter.type.substitute(bindings)
    if (!isAssignable(argument.type, expectedType)) return null
    if (argument.type.classOrNull != expectedType.classOrNull) exact = false
  }
  if (varargIndex >= 0) {
    val elementType = parameters[varargIndex].varargElementType!!.substitute(bindings)
    if (varargElements.any { !isAssignable(it.type, elementType) }) return null
    assigned[varargIndex] = IrVarargImpl(
      SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, parameters[varargIndex].type.substitute(bindings), elementType, varargElements,
    )
  }
  return Resolved(target, assigned.toList(), bindings, exact)
}

/**
 * Binds type parameters in [parameter] (a declared type) from [argument] (an actual type), structurally:
 * `Box<T>` vs `Box<Int>` binds `T = Int`; a subtype argument is first viewed as the parameter's class
 * (`IntBox : Box<Int>`).
 */
private fun MaterializeEnvironment.unify(
  parameter: IrType,
  argument: IrType,
  variables: Set<IrTypeParameterSymbol>,
  bindings: MutableMap<IrTypeParameterSymbol, IrType>,
) {
  val classifier = parameter.classifierOrNull
  if (classifier is IrTypeParameterSymbol) {
    if (classifier in variables && classifier !in bindings && !argument.isNothing()) {
      bindings[classifier] = if (parameter.isMarkedNullable()) argument.makeNotNull() else argument
    }
    return
  }
  if (classifier !is IrClassSymbol || parameter !is IrSimpleType || argument !is IrSimpleType) return
  val view = asSupertype(argument, classifier, depth = 0) ?: return
  parameter.arguments.zip(view.arguments).forEach { (p, a) ->
    val pType = (p as? IrTypeProjection)?.type ?: return@forEach
    val aType = (a as? IrTypeProjection)?.type ?: return@forEach
    unify(pType, aType, variables, bindings)
  }
}

private fun MaterializeEnvironment.asSupertype(type: IrSimpleType, target: IrClassSymbol, depth: Int): IrSimpleType? {
  if (type.classifier == target) return type
  if (depth > 16) return null
  val irClass = type.classOrNull?.owner ?: return null
  val substitution = irClass.typeParameters.zip(type.arguments).associate { (parameter, argument) ->
    parameter.symbol to ((argument as? IrTypeProjection)?.type ?: builtIns.anyNType)
  }
  return irClass.superTypes.firstNotNullOfOrNull { superType ->
    (superType.substitute(substitution) as? IrSimpleType)?.let { asSupertype(it, target, depth + 1) }
  }
}
