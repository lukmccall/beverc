package beverc.model

import beverc.model.expr.TExpr
import kotlinx.serialization.Serializable

/** A value visible in the template body: the receiver or a [TValueSymbol]. */
@Serializable
public sealed class TValueRef : ModelNode {
  /** The template's extension receiver (the dispatch receiver when generated as a member). */
  @Serializable
  public data object Receiver : TValueRef()
}

/**
 * A declared value: a template parameter ([TParameter]), a local ([TExpr.Variable]), a lambda parameter
 * ([TExpr.LambdaParameter]) or the parameter of an unrolled block. The declaration and its uses hold this same object.
 */
@Serializable
public class TValueSymbol(
  public val name: String
) : TValueRef(), ModelSymbol {
  override fun toString(): String = "TValueSymbol($name)"
}

/** A loop: the [TExpr.Loop] and the [TExpr.Break]s and [TExpr.Continue]s that leave it hold this same object. */
@Serializable
public class TLoopSymbol(public val label: String?) : ModelSymbol {
  override fun toString(): String = "TLoopSymbol($label)"
}

/** What a [TExpr.Return] returns from. */
@Serializable
public sealed class TReturnTarget : ModelNode {
  /** The template function itself. */
  @Serializable
  public data object Template : TReturnTarget()

  /** A lambda: the [TExpr.Lambda] and the `return@label`s in it hold this same object. */
  @Serializable
  public class Lambda : TReturnTarget(), ModelSymbol {
    override fun toString(): String = "TReturnTarget.Lambda"
  }
}

@Serializable
public enum class TAccessor { FUNCTION, GETTER, SETTER }

/** Symbolic reference to a callable that is re-resolved in the target compilation. */
@Serializable
public sealed class TCallee : ModelNode {
  /**
   * A function or property accessor.
   * @property packageFqName e.g. `kotlin.collections`
   * @property className relative class name (`Outer.Inner`) for members, `null` for top-level callables
   * @property signature see `beverc.ir.IrSignatures`; disambiguates overloads
   */
  @Serializable
  public data class Callable(
    val packageFqName: String,
    val className: String?,
    val name: String,
    val accessor: TAccessor,
    val signature: String,
  ) : TCallee()

  /** An IR builtin operator (`EQEQ`, `less`, `CHECK_NOT_NULL`, ...) from `kotlin.internal.ir`. */
  @Serializable
  public data class Builtin(
    val name: String,
    val signature: String
  ) : TCallee()
}
