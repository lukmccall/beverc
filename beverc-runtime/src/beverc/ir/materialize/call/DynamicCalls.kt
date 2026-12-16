package beverc.ir.materialize.call

import beverc.ir.IrFunctionRef
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.isAssignable
import beverc.ir.materialize.namedClass
import beverc.ir.materialize.type
import beverc.ir.materialize.value.constantString
import beverc.model.TDynamicOp
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.types.starProjectedType
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** Resolve template calls by name and handle calls by the symbol captured in the plugin. */
internal fun MaterializeContext.materializeDynamic(node: TExpr.Dynamic): IrExpression = when (node.op) {
  TDynamicOp.GET_MEMBER, TDynamicOp.SET_MEMBER -> byName(node) { name ->
    accessProperty(name, callArguments(node, member = true), isSet = node.op == TDynamicOp.SET_MEMBER)
  }
  TDynamicOp.CALL_MEMBER -> byName(node) { name ->
    val args = callArguments(node, member = true)
    val owner = receiverClass(args.dispatch!!, name)
    val methods = owner.declarations.filterIsInstance<IrSimpleFunction>().filter { it.name.asString() == name }
    resolveCall("${owner.name}.$name", methods, args)
  }
  TDynamicOp.CALL_FUNCTION -> byName(node) { name ->
    val args = callArguments(node)
    resolveCall(name, functionsNamed(name), args)
  }
  TDynamicOp.GET_PROPERTY -> byName(node) { name ->
    val args = callArguments(node)
    resolveCall(name, gettersNamed(name), args)
  }
  TDynamicOp.NEW_INSTANCE -> byName(node) { name ->
    val args = callArguments(node)
    val constructors = namedClass(name).owner.declarations.filterIsInstance<IrConstructor>()
    resolveCall(name, constructors, args)
  }
  TDynamicOp.CALL_REF -> {
    val target = spliceOf<IrFunctionRef>(node.name, "FunctionRef").function
    val args = callArguments(node, member = target.dispatchReceiverParameter != null)
    val result = resolveCall(target.name.asString(), listOf(target), args)
    checkResult(node, result, "'${target.name}' returns")
    result
  }

  TDynamicOp.GET_OBJECT -> byName(node) { name ->
    val owner = namedClass(name).owner
    if (owner.kind != ClassKind.OBJECT) fail("'$name' is not an object")
    IrGetObjectValueImpl(OFFSET, OFFSET, owner.defaultType, owner.symbol)
  }
  TDynamicOp.IS_INSTANCE, TDynamicOp.CAST -> byName(node) { name ->
    val receiver = expr(node.receiver!!)
    val type = namedClass(name).starProjectedType
    if (node.op == TDynamicOp.IS_INSTANCE) {
      IrTypeOperatorCallImpl(OFFSET, OFFSET, builtIns.booleanType, IrTypeOperator.INSTANCEOF, type, receiver)
    } else {
      IrTypeOperatorCallImpl(OFFSET, OFFSET, type, IrTypeOperator.CAST, type, receiver)
    }
  }

  TDynamicOp.REF_GET -> readRef(node)
  TDynamicOp.REF_SET -> writeRef(node)
  TDynamicOp.LIST_RUN -> runExpressions(node)
  TDynamicOp.LIST_SPREAD -> fail("ExprListRef.spread() can only be used as `*list.spread()` in arguments")
  TDynamicOp.TYPE_JAVA_CLASS -> javaClassOf(node)
  TDynamicOp.COERCE -> coerce(node)
  TDynamicOp.FIELD_GET -> readFieldRef(node)
  TDynamicOp.FIELD_SET -> writeFieldRef(node)
}

private inline fun MaterializeContext.byName(node: TExpr.Dynamic, access: (String) -> IrExpression): IrExpression {
  val name = constantString(node.name)
  val result = access(name)
  if (node.op != TDynamicOp.SET_MEMBER) checkResult(node, result, "'$name' has type")
  return result
}

/** A by-name access such as `getMember<Int>` must produce the type the template was checked against. */
private fun MaterializeContext.checkResult(node: TExpr.Dynamic, result: IrExpression, description: String) {
  if (node.type is TType.Dynamic) return
  val expected = type(node.type)
  if (!isAssignable(result.type, expected)) {
    fail("$description ${result.type.render()}, but the template expects ${expected.render()}")
  }
}
