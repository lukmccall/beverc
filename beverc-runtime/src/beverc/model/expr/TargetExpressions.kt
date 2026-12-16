package beverc.model.expr

import beverc.model.TParameterInfo
import beverc.model.TTargetInfo
import beverc.model.TValueSymbol
import kotlinx.serialization.Serializable

/**
 * `receiver.forEachProperty { name, value -> body }` runs [body] once per property when applied.
 * The lambda parameters are the locals [name] and [value]. The body has no trailing `return`.
 */
@Serializable
public data class ExprForEachProperty(
  val receiver: TExpr,
  val name: TValueSymbol,
  val value: TValueSymbol,
  val body: List<TExpr>,
) : TExpr()

/** `forEachParameter { p -> body }` runs [body] once per regular [parameter]. */
@Serializable
public data class ExprForEachParameter(
  val parameter: TValueSymbol,
  val body: List<TExpr>
) : TExpr()

/** `mapParameters` supplies one argument per regular parameter in a by-name call. */
@Serializable
public data class ExprMapParameters(
  val parameter: TValueSymbol,
  val statements: List<TExpr>,
  val result: TExpr,
) : TExpr()

/** A member of [beverc.targetFunction] describes the function the template is applied to. */
@Serializable
public data class ExprTargetInfo(
  val op: TTargetInfo,
  val argument: TExpr?
) : TExpr()

/** A member of a [beverc.TemplateParameter] (`p.name`, `p.value`, `p.hasAnnotation("...")`, ...). */
@Serializable
public data class ExprParameterInfo(
  val parameter: TValueSymbol,
  val op: TParameterInfo,
  val argument: TExpr?,
) : TExpr()
