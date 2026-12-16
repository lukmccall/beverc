package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TReturnTarget
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression

/** A lambda literal: a scope that declares its parameters and is the target of `return@label`. */
internal data object FunctionExpressionReader : ElementReader<IrFunctionExpression>(IrFunctionExpression::class.java) {
  override fun read(element: IrFunctionExpression, context: ReadContext): TExpr.Lambda {
    val lambda = element.function
    val scope = context.nested()
    val target = TReturnTarget.Lambda()
    scope.declareReturnTarget(lambda.symbol, target)

    val parameters = lambda.parameters.map { p ->
      val kind = when (p.kind) {
        IrParameterKind.ExtensionReceiver -> TExpr.LambdaParameterKind.EXTENSION_RECEIVER
        IrParameterKind.Regular -> TExpr.LambdaParameterKind.REGULAR
        else -> fail(p, "lambda parameter of kind ${p.kind}")
      }

      TExpr.LambdaParameter(
        symbol = scope.declare(p.symbol),
        kind = kind,
        type = context.type(p.type, p)
      )
    }

    val body = lambda.body as? IrBlockBody
      ?: fail(element, "lambda without a block body")

    return TExpr.Lambda(
      target = target,
      parameters = parameters,
      returnType = context.type(lambda.returnType, lambda),
      body = body.statements.map(scope::statement),
      type = context.type(element.type, element),
      origin = element.origin.debugName,
      isSuspend = lambda.isSuspend,
    )
  }
}
