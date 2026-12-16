package beverc.internal

import beverc.model.*
import beverc.model.expr.TExpr
import kotlin.enums.enumEntries

private val modelPackage = ModelNode::class.java.packageName + "."

/** Version 1 stores expression classes under their original nested names, such as `TExpr$Call`. */
internal fun modelName(type: Class<*>): String {
  check(type.name.startsWith(modelPackage)) { "Not a model class: ${type.name}" }
  val name = type.name.substring(modelPackage.length)
  return if (name.startsWith("expr.Expr")) "TExpr$" + name.removePrefix("expr.Expr") else name
}

private inline fun <reified T : ModelNode> creator(creator: ModelCreator<T>) = modelName(T::class.java) to creator

/** Only registered nodes can be reconstructed from a baked template. */
internal val modelCreators: Map<String, ModelCreator<*>> = mapOf(
  creator(FunctionTemplate),

  creator(ClassShape),
  creator(ConstructorShape),
  creator(MemberShape.Property),
  creator(MemberShape.Function),

  creator(TTypeParameter),
  creator(TParameter),

  creator(TType.Class),
  creator(TType.TypeParameter),
  creator(TType.This),
  creator(TType.Named),
  creator(TType.Dynamic),
  creator(TTypeArgument.Star),
  creator(TTypeArgument.Projection),

  creator(TValueRef.Receiver),
  creator(TValueSymbol),
  creator(TLoopSymbol),
  creator(TReturnTarget.Template),
  creator(TReturnTarget.Lambda),
  creator(TCallee.Callable),
  creator(TCallee.Builtin),

  creator(TExpr.Const),
  creator(TExpr.GetValue),
  creator(TExpr.SetValue),
  creator(TExpr.Variable),
  creator(TExpr.StringConcat),

  creator(TExpr.GetObject),
  creator(TExpr.GetEnumEntry),
  creator(TExpr.GetField),
  creator(TExpr.ClassReference),
  creator(TExpr.GetClass),
  creator(TExpr.TypeOperator),

  creator(TExpr.Call),
  creator(TExpr.ConstructorCall),
  creator(TExpr.Vararg),
  creator(TExpr.Spread),

  creator(TExpr.Return),
  creator(TExpr.Block),
  creator(TExpr.Branch),
  creator(TExpr.When),
  creator(TExpr.Loop),
  creator(TExpr.Break),
  creator(TExpr.Continue),
  creator(TExpr.Throw),
  creator(TExpr.Catch),
  creator(TExpr.Try),

  creator(TExpr.LambdaParameter),
  creator(TExpr.Lambda),

  creator(TExpr.Dynamic),
  creator(TExpr.TypeArguments),
  creator(TExpr.NamedArgument),

  creator(TExpr.ForEachProperty),
  creator(TExpr.ForEachParameter),
  creator(TExpr.MapParameters),
  creator(TExpr.TargetInfo),
  creator(TExpr.ParameterInfo),
)

private inline fun <reified T : Enum<T>> entries() = modelName(T::class.java) to enumEntries<T>()

internal val modelEnums: Map<String, List<Enum<*>>> = mapOf(
  entries<TVisibility>(),
  entries<TVariance>(),
  entries<TClassKind>(),
  entries<TModality>(),
  entries<TAccessor>(),
  entries<TConstKind>(),
  entries<TDynamicOp>(),
  entries<TTargetInfo>(),
  entries<TParameterInfo>(),
  entries<TExpr.LambdaParameterKind>(),
)
