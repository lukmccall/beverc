package beverc.model.expr

import beverc.model.TDynamicOp
import beverc.model.TType
import kotlinx.serialization.Serializable

/**
 * An access resolved in the target compilation. For a by-name operation, [name] must evaluate to
 * a constant string. For a handle operation, [name] identifies the captured handle.
 */
@Serializable
public data class ExprDynamic(
  val op: TDynamicOp,
  val name: TExpr,
  /** The dispatch receiver for members or the extension receiver for top-level extensions. */
  val receiver: TExpr?,
  /** Extension receiver of a *member* extension (the dispatch receiver is [receiver]). */
  val extensionReceiver: TExpr?,
  /** Explicit type arguments from mirror calls. An empty list requests type inference. */
  val typeArguments: List<TType>,
  /** Positional arguments and [ExprNamedArgument]s. */
  val arguments: List<TExpr>,
  val type: TType,
) : TExpr()

/** `typeArgs(t1, t2)` supplies spliced [beverc.TypeRef]s as explicit type arguments in a by-name call. */
@Serializable
public data class ExprTypeArguments(
  val types: List<TExpr>
) : TExpr()

/** `arg("name", value)` inside an [ExprDynamic] call. [name] is resolved like [ExprDynamic.name]. */
@Serializable
public data class ExprNamedArgument(
  val name: TExpr,
  val value: TExpr
) : TExpr()
