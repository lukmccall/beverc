package beverc.model.expr

import beverc.model.ExpressionNode
import beverc.model.TLoopSymbol
import beverc.model.TReturnTarget
import beverc.model.TType
import kotlinx.serialization.Serializable

/** Return from the template function or from a lambda in it. */
@Serializable
public data class ExprReturn(
  val target: TReturnTarget,
  val value: TExpr
) : TExpr()

@Serializable
public data class ExprBlock(
  val statements: List<TExpr>,
  val type: TType,
  val origin: String?,
  val isComposite: Boolean,
) : TExpr()

@Serializable
public data class ExprBranch(
  val condition: TExpr,
  val result: TExpr,
  val isElse: Boolean
) : ExpressionNode()

@Serializable
public data class ExprWhen(
  val branches: List<ExprBranch>,
  val type: TType,
  val origin: String?
) : TExpr()

@Serializable
public data class ExprLoop(
  val symbol: TLoopSymbol,
  val isDoWhile: Boolean,
  val condition: TExpr,
  val body: TExpr?,
  val origin: String?,
) : TExpr() {
  val label: String? get() = symbol.label
}

@Serializable
public data class ExprBreak(
  val loop: TLoopSymbol
) : TExpr()

@Serializable
public data class ExprContinue(
  val loop: TLoopSymbol
) : TExpr()

@Serializable
public data class ExprThrow(
  val value: TExpr
) : TExpr()

@Serializable
public data class ExprCatch(
  val parameter: ExprVariable,
  val result: TExpr
) : ExpressionNode()

@Serializable
public data class ExprTry(
  val tryResult: TExpr,
  val catches: List<ExprCatch>,
  val finallyExpression: TExpr?,
  val type: TType,
) : TExpr()
