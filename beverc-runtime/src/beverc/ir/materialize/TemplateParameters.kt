package beverc.ir.materialize

import beverc.model.TParameter
import beverc.model.TType
import beverc.model.TValueRef
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.render

/**
 * Bind the template's names in the root scope. A full function body must match its target's signature.
 * A quoted expression or statement only borrows parameters from the enclosing scope.
 */
internal fun MaterializeContext.bindParameters(
  bodyOf: IrSimpleFunction? = null,
): List<Pair<TParameter, IrValueParameter>> {
  val receiver = if (template.receiverType != null && !template.isLambda) {
    val function = targetFunction
    function?.dispatchReceiverParameter
      ?: function?.parameters?.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
  } else {
    null
  }

  if (bodyOf != null) {
    validateSignature(bodyOf, receiver)
  }
  receiver?.let { declare(TValueRef.Receiver, it) }

  val targets = if (template.isLambda) {
    lambdaTargets()
  } else {
    regularParameters
  }
  val bindings = template.regularParameters.zip(targets)
  for ((parameter, target) in bindings) {
    declare(parameter.symbol, target)
  }
  if (bodyOf != null && template.isLambda) {
    validateLambdaTypes(bodyOf, bindings)
  }
  return bindings
}

/**
 * A leading `self: This` binds to the dispatch receiver (the class's `this` in a constructor).
 * The remaining parameters align from the end, including any extension receiver.
 */
private fun MaterializeContext.lambdaTargets(): List<IrValueParameter> {
  val function = targetFunction
  val dispatch = function?.dispatchReceiverParameter ?: (function as? IrConstructor)?.constructedClass?.thisReceiver
  val parameters = template.signatureParameters(asMember = dispatch != null)
  val self = dispatch?.takeIf { parameters.size < template.regularParameters.size }
  val available = function?.parameters.orEmpty()
  val targets = if (self == null) {
    available
  } else {
    available.filterNot { it.kind == IrParameterKind.DispatchReceiver }
  }
  if (parameters.size > targets.size) {
    fail("lambda parameter '${parameters.first().name}' has no matching parameter in the scope it is applied in")
  }
  val aligned = targets.takeLast(parameters.size)
  return if (self == null) aligned else listOf(self) + aligned
}

private fun MaterializeContext.validateSignature(
  function: IrSimpleFunction,
  receiver: IrValueParameter?,
) {
  val count = template.regularParameters.size
  if (template.isLambda) {
    if (count > function.parameters.size) {
      fail(
        "the lambda has $count parameters, but '${function.name}' has only " +
          "${function.parameters.size} (receivers included)"
      )
    }
    return
  }

  val actual = regularParameters.size
  if (count != actual) {
    fail("expected $count parameters, but the generated function has $actual")
  }
  val typeCount = template.typeParameters.size
  if (function.typeParameters.size != typeCount) {
    fail("expected $typeCount type parameters, but the generated function has ${function.typeParameters.size}")
  }
  val receiverType = template.receiverType ?: return
  if (receiver == null) {
    fail(
      "the template has a receiver, but the generated function has neither a dispatch nor an extension receiver"
    )
  }
  val owner = ownerClass
  if (owner != null && receiver.kind == IrParameterKind.DispatchReceiver && receiverType is TType.Class) {
    val required = classSymbol(receiverType.classId)
    if (!owner.defaultType.isSubtypeOfClass(required)) {
      fail(
        "is generated into ${owner.name}, which is not a subtype of the template receiver ${receiverType.classId}"
      )
    }
  }
}

private fun MaterializeContext.validateLambdaTypes(
  function: IrSimpleFunction,
  bindings: List<Pair<TParameter, IrValueParameter>>,
) {
  for ((parameter, target) in bindings) {
    if (parameter.type is TType.This) {
      val owner = ownerClass
      if (owner == null || target.type.classOrNull != owner.symbol) {
        fail(
          "lambda parameter '${parameter.name}: This' is bound to '${target.name}: ${target.type.render()}'; " +
            "`This` must bind to the dispatch receiver"
        )
      }
    } else {
      val expected = type(parameter.type)
      if (!isAssignable(target.type, expected)) {
        fail(
          "lambda parameter '${parameter.name}: ${expected.render()}' cannot be bound to " +
            "'${target.name}: ${target.type.render()}'"
        )
      }
    }
  }
  // A `Dynamic` result is checked where its precise type is known.
  if (template.returnType is TType.Dynamic) return
  val returnType = type(template.returnType)
  if (!isAssignable(returnType, function.returnType)) {
    fail(
      "the lambda returns ${returnType.render()}, but '${function.name}' returns ${function.returnType.render()}"
    )
  }
}
