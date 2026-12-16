package beverc.compiler.read.element.call

import beverc.compiler.BevercNames
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TParameterInfo
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrGetValue

/** `p.name`, `p.value`, ... on the `TemplateParameter` of forEachParameter / mapParameters. */
internal data object TemplateParameterReader : SpecialCallReader {
  override fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
    val name = memberNameIn(target, BevercNames.TEMPLATE_PARAMETER_CLASS_ID)
      ?: return null

    val receiver = call.arguments[0] as? IrGetValue
    val parameter = receiver?.let { context.templateParameter(it.symbol) }
      ?: fail(call, "TemplateParameter members can only be used on the parameter of forEachParameter / mapParameters")

    val op = when (name) {
      "name" -> TParameterInfo.NAME
      "index" -> TParameterInfo.INDEX
      "value" -> TParameterInfo.VALUE
      "hasAnnotation" -> TParameterInfo.HAS_ANNOTATION
      "isSubtypeOf" -> TParameterInfo.IS_SUBTYPE_OF
      else -> fail(call, "TemplateParameter.$name")
    }

    val argument = nameArgument(
      context = context,
      at = call,
      argument = call.arguments.getOrNull(1),
      what = "TemplateParameter.$name"
    )

    return TExpr.ParameterInfo(
      parameter = parameter,
      op = op,
      argument = argument
    )
  }
}
