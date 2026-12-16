package beverc.model.expr

import beverc.model.ExpressionNode
import beverc.model.TReturnTarget
import beverc.model.TType
import beverc.model.TValueSymbol
import kotlinx.serialization.Serializable

@Serializable
public enum class ExprLambdaParameterKind { EXTENSION_RECEIVER, REGULAR }

@Serializable
public data class ExprLambdaParameter(
  val symbol: TValueSymbol,
  val kind: ExprLambdaParameterKind,
  val type: TType,
) : ExpressionNode() {
  val name: String get() = symbol.name
}

@Serializable
public data class ExprLambda(
  val target: TReturnTarget.Lambda,
  val parameters: List<ExprLambdaParameter>,
  val returnType: TType,
  val body: List<TExpr>,
  val type: TType,
  val origin: String?,
  val isSuspend: Boolean = false,
) : TExpr()
