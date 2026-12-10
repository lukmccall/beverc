package beverc.ir.materialize

import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.IrExpression

/**
 * Turns one kind of model node [T] into IR in the target compilation. The [MaterializeContext] holds what is in scope
 * where the node is; the materializer materializes the nested nodes with it, or with a nested context when [T] opens a
 * scope.
 */
internal abstract class ExprMaterializer<T : TExpr>(private val nodeClass: Class<T>) {
  abstract fun materialize(node: T, context: MaterializeContext): IrExpression

  /** Materializes [node], which must be a [T]. */
  fun materializeAny(node: TExpr, context: MaterializeContext): IrExpression =
    materialize(nodeClass.cast(node), context)

  companion object {
    /**
     * Every model node and the IR it becomes. The `when` is exhaustive: a new kind of [TExpr] must be added here.
     * A [TExpr.Variable] is a statement, see [MaterializeContext.statement].
     */
    fun materializerOf(node: TExpr): ExprMaterializer<*> = when (node) {
      is TExpr.Variable -> Rejected("a variable declaration is used as an expression")
      is TExpr.Const -> ConstMaterializer                       // → IrConst
      is TExpr.GetValue -> GetValueMaterializer                 // → IrGetValue, or the constant of a splice
      is TExpr.SetValue -> SetValueMaterializer                 // → IrSetValue
      is TExpr.Call -> CallMaterializer                         // → IrCall (constant `!` and `==` folded)
      is TExpr.ConstructorCall -> ConstructorCallMaterializer   // → IrConstructorCall
      is TExpr.GetObject -> GetObjectMaterializer               // → IrGetObjectValue
      is TExpr.GetEnumEntry -> GetEnumEntryMaterializer         // → IrGetEnumValue
      is TExpr.GetField -> GetFieldMaterializer                 // → IrGetField
      is TExpr.ClassReference -> ClassReferenceMaterializer     // → IrClassReference
      is TExpr.GetClass -> GetClassMaterializer                 // → IrGetClass
      is TExpr.Return -> ReturnMaterializer                     // → IrReturn
      is TExpr.Block -> BlockMaterializer                       // → IrBlock, IrComposite
      is TExpr.When -> WhenMaterializer                         // → IrWhen (constant branches pruned)
      is TExpr.StringConcat -> StringConcatMaterializer         // → IrStringConcatenation
      is TExpr.TypeOperator -> TypeOperatorMaterializer         // → IrTypeOperatorCall (static upcasts dropped)
      is TExpr.Loop -> LoopMaterializer                         // → IrWhileLoop, IrDoWhileLoop
      is TExpr.Break -> BreakMaterializer                       // → IrBreak
      is TExpr.Continue -> ContinueMaterializer                 // → IrContinue
      is TExpr.Throw -> ThrowMaterializer                       // → IrThrow
      is TExpr.Try -> TryMaterializer                           // → IrTry
      is TExpr.Vararg -> VarargMaterializer                     // → IrVararg
      is TExpr.Lambda -> LambdaMaterializer                     // → IrFunctionExpression
      is TExpr.Dynamic -> DynamicMaterializer                   // → the member / function / class resolved by name
      is TExpr.ForEachProperty -> ForEachPropertyMaterializer   // → one block per property
      is TExpr.ForEachParameter -> ForEachParameterMaterializer // → one block per parameter
      is TExpr.ParameterInfo -> ParameterInfoMaterializer       // → a constant, or the parameter's value
      is TExpr.TargetInfo -> TargetInfoMaterializer             // → a constant
      is TExpr.Spread -> Rejected("spread operator outside of a vararg")
      is TExpr.NamedArgument -> Rejected("named argument outside of a by-name call")
      is TExpr.TypeArguments -> Rejected("typeArgs(...) outside of a by-name call")
      is TExpr.MapParameters -> Rejected("mapParameters { } can only be used as an argument of a by-name call")
    }
  }
}

/** A node that is only valid inside another one (e.g. a spread inside a vararg). */
private class Rejected(private val what: String) : ExprMaterializer<TExpr>(TExpr::class.java) {
  override fun materialize(node: TExpr, context: MaterializeContext): IrExpression = context.fail(what)
}
