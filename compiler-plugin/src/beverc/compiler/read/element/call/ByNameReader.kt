package beverc.compiler.read.element.call

import beverc.compiler.extensionReceiverIndex
import beverc.compiler.read.element.ReadContext
import beverc.compiler.regularIndices
import beverc.model.TDynamicOp
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall

/** `getMember`, `newInstance`, `callFunction`, ... (beverc/Dynamic.kt): resolved by name in the target compilation. */
internal data object ByNameReader : BevercApiReader() {
  /** A by-name intrinsic; a member extension takes its extension receiver after the name. */
  private class ByName(val op: TDynamicOp, val takesMemberExtensionReceiver: Boolean = false)

  private val INTRINSICS = mapOf(
    "getMember" to ByName(TDynamicOp.GET_MEMBER),
    "setMember" to ByName(TDynamicOp.SET_MEMBER),
    "callMember" to ByName(TDynamicOp.CALL_MEMBER),
    "callMemberExtension" to ByName(TDynamicOp.CALL_MEMBER, takesMemberExtensionReceiver = true),
    "getMemberExtension" to ByName(TDynamicOp.GET_MEMBER, takesMemberExtensionReceiver = true),
    "callFunction" to ByName(TDynamicOp.CALL_FUNCTION),
    "callExtension" to ByName(TDynamicOp.CALL_FUNCTION),
    "getProperty" to ByName(TDynamicOp.GET_PROPERTY),
    "getExtension" to ByName(TDynamicOp.GET_PROPERTY),
    "newInstance" to ByName(TDynamicOp.NEW_INSTANCE),
    "objectInstance" to ByName(TDynamicOp.GET_OBJECT),
    "isInstanceOf" to ByName(TDynamicOp.IS_INSTANCE),
    "castTo" to ByName(TDynamicOp.CAST),
  )

  override fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr? {
    val intrinsic = INTRINSICS[name] ?: return null
    val receiverIndex = target.extensionReceiverIndex
    val regular = target.regularIndices
    val receiver = if (receiverIndex >= 0) {
      context.expr(
        call.arguments[receiverIndex]
          ?: error("'call.arguments[receiverIndex]' must not be null")
      )
    } else {
      null
    }

    // Must be constant when the template is applied (checked then): a literal, a captured value,
    // `targetFunction.name`, `p.name`, or a string template of those.
    val memberName = context.expr(call.arguments[regular[0]]!!)
    var rest = regular.drop(1)
    // callMemberExtension / getMemberExtension: the next argument is the extension receiver of the member.
    val extensionReceiver = if (intrinsic.takesMemberExtensionReceiver) {
      context.expr(
        call.arguments[rest.first()]
          ?: error("'call.arguments[rest.first()]' must not be null")
      )
        .also { rest = rest.drop(1) }
    } else {
      null
    }

    val arguments = rest.flatMap { varargElements(context, call, call.arguments[it], name) }
    return TExpr.Dynamic(
      op = intrinsic.op,
      name = memberName,
      receiver = receiver,
      extensionReceiver = extensionReceiver,
      typeArguments = emptyList(),
      arguments = arguments,
      type = context.type(call.type, call),
    )
  }
}
