package beverc.compiler.read.element.call

import beverc.compiler.BevercNames
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.*
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable

/** `targetFunction.name`, `targetFunction.hasAnnotation(...)`, ...: compile-time facts about the target. */
internal data object TargetFunctionReader : SpecialCallReader {
  override fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
    val name = memberNameIn(target, BevercNames.TARGET_FUNCTION_CLASS_ID) ?: return null
    val receiver = (call.arguments[0] as? IrCall)?.symbol?.owner?.correspondingPropertySymbol?.owner
    if (receiver?.fqNameWhenAvailable != BevercNames.TARGET_FUNCTION) {
      fail(call, "TargetFunction members can only be used directly on `targetFunction`")
    }
    val op = when (name) {
      "name" -> TTargetInfo.NAME
      "parameterCount" -> TTargetInfo.PARAMETER_COUNT
      "hasAnnotation" -> TTargetInfo.HAS_ANNOTATION
      else -> fail(call, "TargetFunction.$name")
    }
    return TExpr.TargetInfo(op, nameArgument(context, call, call.arguments.getOrNull(1), "TargetFunction.$name"))
  }
}
