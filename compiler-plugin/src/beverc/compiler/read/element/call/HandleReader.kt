package beverc.compiler.read.element.call

import beverc.compiler.BevercNames
import beverc.compiler.extensionReceiverIndex
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.compiler.regularIndices
import beverc.model.TDynamicOp
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.classId

/**
 * The beverc handles (beverc/Quotes.kt) captured by a template lambda: `ref.get()`, `list.spread()`,
 * `type.javaClass()`, `x.coerceTo(type)`, `x.getField(field)`, `ref.call(args)`, `receiver.callMember(ref, args)`, ...
 */
internal data object HandleReader : BevercApiReader() {
  override fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr? {
    val extensionIndex = target.extensionReceiverIndex
    val regular = target.regularIndices
    val receiverClass = if (extensionIndex >= 0) {
      target.parameters[extensionIndex].type.classOrNull?.owner?.classId
    } else {
      null
    }
    val type = context.type(call.type, call)

    fun handle(argument: IrExpression?): TExpr {
      val read = context.expr(argument ?: fail(call, "missing handle in $name()"))
      if (read !is TExpr.GetValue) {
        fail(argument, "a beverc handle must be a value captured by the template lambda")
      }
      return read
    }

    fun receiverHandle() = handle(call.arguments[extensionIndex])

    fun receiver() = context.expr(call.arguments[extensionIndex]!!)

    fun dynamic(
      op: TDynamicOp,
      name: TExpr,
      receiver: TExpr? = null,
      arguments: List<TExpr> = emptyList()
    ): TExpr.Dynamic {
      return TExpr.Dynamic(
        op = op,
        name = name,
        receiver = receiver,
        extensionReceiver = null,
        typeArguments = emptyList(),
        arguments = arguments,
        type = type
      )
    }

    return when {
      name == "get" && receiverClass == BevercNames.EXPR_REF_CLASS_ID ->
        dynamic(TDynamicOp.REF_GET, receiverHandle())

      name == "set" && receiverClass == BevercNames.EXPR_REF_CLASS_ID ->
        dynamic(TDynamicOp.REF_SET, receiverHandle(), arguments = listOf(context.expr(call.arguments[regular[0]]!!)))

      name == "spread" && receiverClass == BevercNames.EXPR_LIST_REF_CLASS_ID ->
        dynamic(TDynamicOp.LIST_SPREAD, receiverHandle())

      name == "run" && receiverClass == BevercNames.EXPR_LIST_REF_CLASS_ID ->
        dynamic(TDynamicOp.LIST_RUN, receiverHandle())

      name == "javaClass" && receiverClass == BevercNames.TYPE_REF_CLASS_ID ->
        dynamic(TDynamicOp.TYPE_JAVA_CLASS, receiverHandle())

      name == "get" && receiverClass == BevercNames.FIELD_REF_CLASS_ID ->
        dynamic(TDynamicOp.FIELD_GET, receiverHandle())

      name == "coerceTo" ->
        dynamic(TDynamicOp.COERCE, handle(call.arguments[regular[0]]), receiver = receiver())

      name == "getField" ->
        dynamic(TDynamicOp.FIELD_GET, handle(call.arguments[regular[0]]), receiver = receiver())

      name == "setField" -> {
        val receiver = call.arguments[extensionIndex]!!
        val isStatic = receiver is IrConst && receiver.value == null
        dynamic(
          TDynamicOp.FIELD_SET,
          handle(call.arguments[regular[0]]),
          receiver = if (isStatic) {
            null
          } else {
            context.expr(receiver)
          },
          arguments = listOf(context.expr(call.arguments[regular[1]]!!)),
        )
      }

      name == "typeArgs" -> fail(call, "typeArgs(...) can only be used as an argument of a by-name call")
      isFunctionRefCall(target, name) -> functionRefCall(context, call, target, name)
      else -> null
    }
  }

  private fun isFunctionRefCall(target: IrSimpleFunction, name: String): Boolean {
    val firstRegular = target.parameters.firstOrNull { it.kind == IrParameterKind.Regular }
    return (name == "call" && target.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) ||
      (name == "callMember" && firstRegular?.type?.classOrNull?.owner?.classId == BevercNames.FUNCTION_REF_CLASS_ID)
  }

  /** `ref.call(args)` / `receiver.callMember(ref, args)`: the function is the spliced FunctionRef. */
  private fun functionRefCall(context: ReadContext, call: IrCall, target: IrSimpleFunction, name: String): TExpr {
    val extensionIndex = target.extensionReceiverIndex
    val regular = target.regularIndices
    val (refArgument, receiver, varargIndex) = if (name == "call") {
      Triple(
        call.arguments[extensionIndex]!!,
        null,
        regular.getOrNull(0)
      )
    } else {
      Triple(
        call.arguments[regular[0]]!!,
        context.expr(call.arguments[extensionIndex]!!),
        regular.getOrNull(1)
      )
    }
    val ref = context.expr(refArgument)
    if (ref !is TExpr.GetValue) {
      fail(refArgument, "a FunctionRef must be a value captured by the template lambda")
    }
    val arguments = varargElements(context, call, varargIndex?.let { call.arguments[it] }, name)
    return TExpr.Dynamic(
      op = TDynamicOp.CALL_REF,
      name = ref,
      receiver = receiver,
      extensionReceiver = null,
      typeArguments = emptyList(),
      arguments = arguments,
      type = context.type(call.type, call)
    )
  }
}
