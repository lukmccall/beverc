package beverc.ir.materialize

import beverc.model.TExpr
import beverc.model.TType
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

private const val O = SYNTHETIC_OFFSET

internal data object ReturnMaterializer : ExprMaterializer<TExpr.Return>(TExpr.Return::class.java) {
  override fun materialize(node: TExpr.Return, context: MaterializeContext): IrExpression =
    IrReturnImpl(O, O, context.builtIns.nothingType, context.returnTarget(node.target), context.expr(node.value))
}

/**
 * A block: a scope of its own; a composite is not one (its variables stay visible after it). The last statement of a
 * value block is its value: it is kept when tidying.
 */
internal data object BlockMaterializer : ExprMaterializer<TExpr.Block>(TExpr.Block::class.java) {
  override fun materialize(node: TExpr.Block, context: MaterializeContext): IrExpression {
    val scope = if (node.isComposite) context else context.nested()
    val blockType = context.type(node.type)
    val materialized = node.statements.map(scope::statement)
    val statements = if (blockType.isUnit()) context.tidy(materialized)
    else context.tidy(materialized.dropLast(1)) + materialized.takeLast(1)
    return if (node.isComposite) {
      IrCompositeImpl(O, O, blockType, context.origin(node.origin)).also { it.statements.addAll(statements) }
    } else {
      IrBlockImpl(O, O, blockType, context.origin(node.origin), statements)
    }
  }
}

/**
 * Branches whose condition is a constant when the template is applied (e.g. `p.hasAnnotation("...")`) are
 * resolved now: false branches are dropped without being materialized, so they may contain code that would
 * not resolve for this function; a true branch ends the `when`.
 */
internal data object WhenMaterializer : ExprMaterializer<TExpr.When>(TExpr.When::class.java) {
  override fun materialize(node: TExpr.When, context: MaterializeContext): IrExpression {
    val branches = mutableListOf<IrBranch>()
    for (branch in node.branches) {
      val condition = context.expr(branch.condition)
      val constant = (condition as? IrConst)?.value as? Boolean
      when {
        constant == false -> continue
        constant == true -> {
          if (branches.isEmpty()) return context.expr(branch.result)
          branches += IrElseBranchImpl(O, O, condition, context.expr(branch.result))
          break
        }
        branch.isElse -> { branches += IrElseBranchImpl(O, O, condition, context.expr(branch.result)); break }
        else -> branches += IrBranchImpl(O, O, condition, context.expr(branch.result))
      }
    }
    if (branches.isEmpty()) return IrBlockImpl(O, O, context.builtIns.unitType, null, emptyList())
    // `if (c) a.get<Dynamic>() else b.get<Dynamic>()` is `Any?` in the template; when every branch has the same
    // real type, that is the type (so a primitive is not boxed).
    // `Nothing` branches (`null`, `throw`) carry no type, except that `null` makes the result nullable.
    val resultTypes = branches.map { it.result.type }
    val informative = resultTypes.filterNot { it.isNothing() || it.isNullableNothing() }.map { it.makeNotNull() }.distinct()
    val nullable = resultTypes.any { it.isMarkedNullable() }
    val whenType = if (node.type is TType.Dynamic && informative.size == 1) {
      informative.single().let { if (nullable) it.makeNullable() else it }
    } else {
      context.type(node.type)
    }
    return IrWhenImpl(O, O, whenType, context.origin(node.origin), branches)
  }
}

/**
 * `while` / `do-while`: a scope in which the loop is declared. In do-while loops the condition may see variables
 * declared in the body.
 */
internal data object LoopMaterializer : ExprMaterializer<TExpr.Loop>(TExpr.Loop::class.java) {
  override fun materialize(node: TExpr.Loop, context: MaterializeContext): IrExpression {
    val unit = context.builtIns.unitType
    val loop: IrLoop =
      if (node.isDoWhile) IrDoWhileLoopImpl(O, O, unit, context.origin(node.origin))
      else IrWhileLoopImpl(O, O, unit, context.origin(node.origin))
    loop.label = node.label
    val scope = context.nested()
    scope.declareLoop(node.symbol, loop)
    if (node.isDoWhile) {
      loop.body = node.body?.let(scope::expr)
      loop.condition = scope.expr(node.condition)
    } else {
      loop.condition = scope.expr(node.condition)
      loop.body = node.body?.let(scope::expr)
    }
    return loop
  }
}

internal data object BreakMaterializer : ExprMaterializer<TExpr.Break>(TExpr.Break::class.java) {
  override fun materialize(node: TExpr.Break, context: MaterializeContext): IrExpression =
    IrBreakImpl(O, O, context.builtIns.nothingType, context.loop(node.loop))
}

internal data object ContinueMaterializer : ExprMaterializer<TExpr.Continue>(TExpr.Continue::class.java) {
  override fun materialize(node: TExpr.Continue, context: MaterializeContext): IrExpression =
    IrContinueImpl(O, O, context.builtIns.nothingType, context.loop(node.loop))
}

internal data object ThrowMaterializer : ExprMaterializer<TExpr.Throw>(TExpr.Throw::class.java) {
  override fun materialize(node: TExpr.Throw, context: MaterializeContext): IrExpression =
    IrThrowImpl(O, O, context.builtIns.nothingType, context.expr(node.value))
}

/** `try { } catch (e: E) { } finally { }`. Each catch is a scope that declares its parameter. */
internal data object TryMaterializer : ExprMaterializer<TExpr.Try>(TExpr.Try::class.java) {
  override fun materialize(node: TExpr.Try, context: MaterializeContext): IrExpression = IrTryImpl(
    O, O, context.type(node.type),
    context.expr(node.tryResult),
    node.catches.map {
      val scope = context.nested()
      IrCatchImpl(O, O, VariableMaterializer.materialize(it.parameter, scope), scope.expr(it.result))
    },
    node.finallyExpression?.let(context::expr),
  )
}

/**
 * A lambda literal: a local function, and a scope that declares its parameters and its return target. The
 * declarations in its body get the function as their parent.
 */
internal data object LambdaMaterializer : ExprMaterializer<TExpr.Lambda>(TExpr.Lambda::class.java) {
  override fun materialize(node: TExpr.Lambda, context: MaterializeContext): IrExpression {
    val lambda = context.environment.factory.buildFun {
      startOffset = O
      endOffset = O
      origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
      name = SpecialNames.ANONYMOUS
      visibility = DescriptorVisibilities.LOCAL
      returnType = context.type(node.returnType)
      isSuspend = node.isSuspend
    }
    lambda.parent = context.parent
    val scope = context.nested(parent = lambda)
    for (p in node.parameters) {
      val parameter = buildValueParameter(lambda) {
        name = Name.guessByFirstCharacter(p.name)
        type = context.type(p.type)
        kind = when (p.kind) {
          TExpr.LambdaParameterKind.EXTENSION_RECEIVER -> IrParameterKind.ExtensionReceiver
          TExpr.LambdaParameterKind.REGULAR -> IrParameterKind.Regular
        }
      }
      lambda.parameters += parameter
      scope.declare(p.symbol, parameter)
    }
    scope.declareReturnTarget(node.target, lambda.symbol)
    lambda.body = context.environment.factory.createBlockBody(O, O, context.tidy(node.body.map(scope::statement)))
    return IrFunctionExpressionImpl(
      O, O, context.type(node.type), lambda, context.origin(node.origin) ?: IrStatementOrigin.LAMBDA,
    )
  }
}
