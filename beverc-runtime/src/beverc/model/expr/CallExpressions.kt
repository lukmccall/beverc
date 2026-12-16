package beverc.model.expr

import beverc.model.TCallee
import beverc.model.TType
import kotlinx.serialization.Serializable

/** Function or accessor call. [arguments] follow the callee's full parameter list, including receivers. */
@Serializable
public data class ExprCall(
  val callee: TCallee,
  val typeArguments: List<TType>,
  val arguments: List<TExpr?>,
  val type: TType,
  val origin: String?,
) : TExpr()

@Serializable
public data class ExprConstructorCall(
  val classId: String,
  val signature: String,
  /** Type arguments of the class followed by type arguments of the constructor itself. */
  val typeArguments: List<TType>,
  val constructorTypeArgumentsCount: Int,
  val arguments: List<TExpr?>,
  val type: TType,
  val origin: String?,
) : TExpr()

@Serializable
public data class ExprVararg(
  val elements: List<TExpr>,
  val elementType: TType,
  val type: TType
) : TExpr()

/** `*array` inside an [ExprVararg]. */
@Serializable
public data class ExprSpread(
  val expression: TExpr
) : TExpr()
