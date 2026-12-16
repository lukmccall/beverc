package beverc.compiler.read.element.call

import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TDynamicOp
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall

/** `mirror<M>()` / `construct<M>(args)`: the class comes from the named mirror `M`. */
internal data object MirrorInstanceReader : BevercApiReader() {
  override fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr? {
    if (name != "mirror" && name != "construct") {
      return null
    }

    val mirrorType = context.type(
      call.typeArguments.single()
        ?: fail(call, "$name() without a type argument"),
      call
    )
    val mirrored = (mirrorType as? TType.Named)?.fqName
      ?: fail(call, "$name<...>() needs a mirror named after a class, e.g. @Mirror(\"com.example.Registry\")")

    val argument = call.arguments.getOrNull(0)
    val arguments = varargElements(context, call, argument, name)

    val op = if (name == "mirror") {
      TDynamicOp.GET_OBJECT
    } else {
      TDynamicOp.NEW_INSTANCE
    }

    return TExpr.Dynamic(
      op = op,
      name = stringConst(mirrored),
      receiver = null,
      extensionReceiver = null,
      typeArguments = emptyList(),
      arguments = arguments,
      type = mirrorType
    )
  }
}
