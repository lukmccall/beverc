package beverc.ir.materialize.controlflow

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.statement
import beverc.ir.materialize.type
import beverc.ir.materialize.value.materializeVariable
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCatchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCompositeImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrDoWhileLoopImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTryImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhileLoopImpl
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/**
 * A composite shares its enclosing scope, so declarations stay visible after it.
 * A value block must keep its final expression even when it has no side effects.
 */
internal fun MaterializeContext.materializeBlock(node: TExpr.Block): IrExpression {
  val blockType = type(node.type)
  fun body() = node.statements.map(::statement)
  val materialized = if (node.isComposite) body() else inScope { body() }
  val statements = if (blockType.isUnit()) {
    tidy(materialized)
  } else {
    tidy(materialized.dropLast(1)) + materialized.takeLast(1)
  }
  return if (node.isComposite) {
    IrCompositeImpl(OFFSET, OFFSET, blockType, origin(node.origin)).also { it.statements.addAll(statements) }
  } else {
    IrBlockImpl(OFFSET, OFFSET, blockType, origin(node.origin), statements)
  }
}

/** A do-while condition can use variables declared in the body, so build the body first. */
internal fun MaterializeContext.materializeLoop(node: TExpr.Loop): IrExpression {
  val unit = builtIns.unitType
  val loop: IrLoop =
    if (node.isDoWhile) IrDoWhileLoopImpl(OFFSET, OFFSET, unit, origin(node.origin))
    else IrWhileLoopImpl(OFFSET, OFFSET, unit, origin(node.origin))
  loop.label = node.label
  inScope {
    declareLoop(node.symbol, loop)
    if (node.isDoWhile) {
      loop.body = node.body?.let(::expr)
      loop.condition = expr(node.condition)
    } else {
      loop.condition = expr(node.condition)
      loop.body = node.body?.let(::expr)
    }
  }
  return loop
}

/** Each catch parameter is visible only in its own handler. */
internal fun MaterializeContext.materializeTry(node: TExpr.Try): IrExpression = IrTryImpl(
  OFFSET, OFFSET, type(node.type),
  expr(node.tryResult),
  node.catches.map { handler ->
    inScope {
      val parameter = materializeVariable(handler.parameter)
      IrCatchImpl(OFFSET, OFFSET, parameter, expr(handler.result))
    }
  },
  node.finallyExpression?.let(::expr),
)

/** A lambda owns its parameters, local declarations and return target. */
internal fun MaterializeContext.materializeLambda(node: TExpr.Lambda): IrExpression {
  val lambda = factory.buildFun {
    startOffset = OFFSET
    endOffset = OFFSET
    origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
    name = SpecialNames.ANONYMOUS
    visibility = DescriptorVisibilities.LOCAL
    returnType = type(node.returnType)
    isSuspend = node.isSuspend
  }
  lambda.parent = parent

  inScope(parent = lambda) {
    for (parameter in node.parameters) {
      val irParameter = buildValueParameter(lambda) {
        name = Name.guessByFirstCharacter(parameter.name)
        type = type(parameter.type)
        kind = when (parameter.kind) {
          TExpr.LambdaParameterKind.EXTENSION_RECEIVER -> IrParameterKind.ExtensionReceiver
          TExpr.LambdaParameterKind.REGULAR -> IrParameterKind.Regular
        }
      }
      lambda.parameters += irParameter
      declare(parameter.symbol, irParameter)
    }

    declareReturnTarget(node.target, lambda.symbol)
    lambda.body = factory.createBlockBody(OFFSET, OFFSET, tidy(node.body.map(::statement)))
  }
  return IrFunctionExpressionImpl(
    OFFSET, OFFSET, type(node.type), lambda, origin(node.origin) ?: IrStatementOrigin.LAMBDA,
  )
}
