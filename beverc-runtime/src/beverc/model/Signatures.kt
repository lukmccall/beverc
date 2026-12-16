package beverc.model

import beverc.model.expr.TExpr
import kotlinx.serialization.Serializable

@Serializable
public enum class TVisibility {
  PUBLIC,
  INTERNAL,
  PROTECTED,
  PRIVATE
}

@Serializable
public enum class TVariance { INVARIANT, IN, OUT }

@Serializable
public class TTypeParameter(
  public val name: String,
  public val variance: TVariance,
  public val isReified: Boolean,
  public val bounds: List<TType>,
) : ModelNode

/** A value parameter shared by function templates and class shapes. */
@Serializable
public class TParameter(
  /** What the template body refers to the parameter by (see [TExpr.GetValue]). */
  public val symbol: TValueSymbol,
  public val type: TType,
  public val isSplice: Boolean,
  public val varargElementType: TType?,
  public val isCrossinline: Boolean,
  public val isNoinline: Boolean,
  public val defaultValue: TExpr?,
) : ModelNode {
  public val name: String
    get() = symbol.name
}
