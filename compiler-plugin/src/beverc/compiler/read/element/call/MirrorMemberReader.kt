package beverc.compiler.read.element.call

import beverc.compiler.extensionReceiverIndex
import beverc.compiler.mirrorTarget
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TDynamicOp
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall

/** Member access on a `@Mirror` interface: resolved by name in the target compilation. */
internal data object MirrorMemberReader : SpecialCallReader {
  override fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
    val property = target.correspondingPropertySymbol?.owner
    val mirror = (target.parent as? IrClass)?.takeIf { it.mirrorTarget() != null }
      ?: return null

    if (target.parameters.any { it.kind == IrParameterKind.Context }) {
      fail(call, "context parameters in mirror ${mirror.name}")
    }

    val receiver = call.arguments[0] ?: fail(call, "mirror access without a receiver")
    val extensionIndex = target.extensionReceiverIndex
    val extensionReceiver = if (extensionIndex >= 0) {
      context.expr(call.arguments[extensionIndex]!!)
    } else {
      null
    }

    val regular = target.parameters.withIndex().filter { it.value.kind == IrParameterKind.Regular }
    val allGiven = regular.all { call.arguments[it.index] != null }
    val arguments = regular.mapNotNull { (index, parameter) ->
      val argument = call.arguments[index] ?: return@mapNotNull null
      if (allGiven) {
        context.expr(argument)
      } else {
        TExpr.NamedArgument(
          stringConst(parameter.name.asString()),
          context.expr(argument)
        )
      }
    }

    val (op, name) = when {
      property == null -> TDynamicOp.CALL_MEMBER to target.name
      property.getter == target -> TDynamicOp.GET_MEMBER to property.name
      else -> TDynamicOp.SET_MEMBER to property.name
    }

    val typeArguments = call.typeArguments.map {
      context.type(
        it ?: fail(call, "mirror call without type arguments"),
        call
      )
    }

    return TExpr.Dynamic(
      op = op,
      name = stringConst(name.asString()),
      receiver = context.expr(receiver),
      extensionReceiver = extensionReceiver,
      typeArguments = typeArguments,
      arguments = arguments,
      type = context.type(call.type, call),
    )
  }
}
