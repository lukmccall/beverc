package beverc.model.expr

import beverc.model.TConstKind
import beverc.model.TType
import beverc.model.TValueRef
import beverc.model.TValueSymbol
import kotlinx.serialization.Serializable

@Serializable
public data class ExprConst(
  val kind: TConstKind,
  val value: String?,
  val type: TType
) : TExpr()

@Serializable
public data class ExprGetValue(
  val ref: TValueRef
) : TExpr()

@Serializable
public data class ExprSetValue(
  val ref: TValueRef,
  val value: TExpr,
  val origin: String?
) : TExpr()

/** Declaration of a local variable. Only valid as a statement. */
@Serializable
public data class ExprVariable(
  val symbol: TValueSymbol,
  val type: TType,
  val isVar: Boolean,
  val origin: String?,
  val initializer: TExpr?,
) : TExpr() {
  val name: String get() = symbol.name
}

@Serializable
public data class ExprStringConcat(
  val arguments: List<TExpr>,
  val type: TType
) : TExpr()
