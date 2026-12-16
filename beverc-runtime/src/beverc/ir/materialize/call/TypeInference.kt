package beverc.ir.materialize.call

import beverc.ir.materialize.MaterializeContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.substitute

/** Bind explicit type arguments first, then infer the rest from arguments and the expected result type. */
internal fun MaterializeContext.inferTypes(
  target: IrFunction,
  args: CallArguments,
  matched: MatchedArguments,
): Map<IrTypeParameterSymbol, IrType>? {
  val ownTypeParameters = target.typeParameters.map { it.symbol }
  val classTypeParameters = when {
    target is IrConstructor -> target.constructedClass.typeParameters.map { it.symbol }
    target.dispatchReceiverParameter != null -> (target.parent as? IrClass)?.typeParameters.orEmpty().map { it.symbol }
    else -> emptyList()
  }
  val allParameters = classTypeParameters + ownTypeParameters
  val variables = allParameters.toSet()
  val bindings = HashMap<IrTypeParameterSymbol, IrType>()
  if (args.explicitTypeArguments.isNotEmpty()) {
    // A constructor call like Box<Int>(1) also supplies the class type arguments.
    val explicitParameters = if (target is IrConstructor) allParameters else ownTypeParameters
    if (args.explicitTypeArguments.size != explicitParameters.size) return null
    explicitParameters.forEachIndexed { index, parameter -> bindings[parameter] = args.explicitTypeArguments[index] }
  }
  if (bindings.size == variables.size) return bindings

  for ((index, parameter) in target.parameters.withIndex()) {
    val argument = matched.values[index] ?: continue
    unify(parameter.type, argument.type, variables, bindings)
  }
  matched.varargParameter?.let { parameter ->
    val elementType = parameter.varargElementType!!
    matched.varargElements.forEach { unify(elementType, it.type, variables, bindings) }
  }
  val resultType = if (target is IrConstructor) target.constructedClass.defaultType else target.returnType
  if (args.expectedType != null) unify(resultType, args.expectedType, variables, bindings)
  for (variable in variables) {
    if (variable !in bindings) {
      val bound = variable.owner.superTypes.firstOrNull()?.takeIf { it.classifierOrNull !is IrTypeParameterSymbol }
      bindings[variable] = bound ?: builtIns.anyNType
    }
  }

  return bindings
}

/**
 * Matching `Box<T>` against `Box<Int>` binds `T` to `Int`. For a subclass such as `IntBox`,
 * first find the corresponding `Box<Int>` supertype.
 */
private fun MaterializeContext.unify(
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
  for ((declared, actual) in parameter.arguments.zip(view.arguments)) {
    if (declared !is IrTypeProjection || actual !is IrTypeProjection) continue
    unify(declared.type, actual.type, variables, bindings)
  }
}

private fun MaterializeContext.asSupertype(type: IrSimpleType, target: IrClassSymbol, depth: Int): IrSimpleType? {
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
