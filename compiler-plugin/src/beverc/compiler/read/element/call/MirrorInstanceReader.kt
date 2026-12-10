package beverc.compiler.read.element.call

import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.*
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.*

/** `mirror<M>()` / `construct<M>(args)`: the class comes from the named mirror `M`. */
internal data object MirrorInstanceReader : BevercApiReader() {
  override fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr? {
    if (name != "mirror" && name != "construct") return null
    val mirrorType = context.type(call.typeArguments.single() ?: fail(call, "$name() without a type argument"), call)
    val mirrored = (mirrorType as? TType.Named)?.fqName
      ?: fail(call, "$name<...>() needs a mirror named after a class, e.g. @Mirror(\"com.example.Registry\")")
    val arguments = varargElements(context, call, call.arguments.getOrNull(0), name)
    val op = if (name == "mirror") TDynamicOp.GET_OBJECT else TDynamicOp.NEW_INSTANCE
    return TExpr.Dynamic(op, stringConst(mirrored), null, null, emptyList(), arguments, mirrorType)
  }
}
