package beverc.model.expr

import beverc.model.ExpressionNode
import kotlinx.serialization.Serializable

/** Expressions and statements of a template body. The `origin` fields store IR statement origins by debug name. */
@Serializable
public sealed class TExpr : ExpressionNode() {
  public typealias Const = ExprConst
  public typealias GetValue = ExprGetValue
  public typealias SetValue = ExprSetValue
  public typealias Variable = ExprVariable
  public typealias StringConcat = ExprStringConcat

  public typealias GetObject = ExprGetObject
  public typealias GetEnumEntry = ExprGetEnumEntry
  public typealias GetField = ExprGetField
  public typealias ClassReference = ExprClassReference
  public typealias GetClass = ExprGetClass
  public typealias TypeOperator = ExprTypeOperator

  public typealias Call = ExprCall
  public typealias ConstructorCall = ExprConstructorCall
  public typealias Vararg = ExprVararg
  public typealias Spread = ExprSpread

  public typealias Return = ExprReturn
  public typealias Block = ExprBlock
  public typealias Branch = ExprBranch
  public typealias When = ExprWhen
  public typealias Loop = ExprLoop
  public typealias Break = ExprBreak
  public typealias Continue = ExprContinue
  public typealias Throw = ExprThrow
  public typealias Catch = ExprCatch
  public typealias Try = ExprTry

  public typealias LambdaParameterKind = ExprLambdaParameterKind
  public typealias LambdaParameter = ExprLambdaParameter
  public typealias Lambda = ExprLambda

  public typealias Dynamic = ExprDynamic
  public typealias TypeArguments = ExprTypeArguments
  public typealias NamedArgument = ExprNamedArgument

  public typealias ForEachProperty = ExprForEachProperty
  public typealias ForEachParameter = ExprForEachParameter
  public typealias MapParameters = ExprMapParameters
  public typealias TargetInfo = ExprTargetInfo
  public typealias ParameterInfo = ExprParameterInfo
}
