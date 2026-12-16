package beverc.compiler.read.element.call

import beverc.compiler.extensionReceiverIndex
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TValueSymbol
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn

/** `forEachProperty { name, value -> }`, `forEachParameter { p -> }`, `mapParameters { p -> }`: unrolled blocks. */
internal data object UnrolledBlockReader : BevercApiReader() {
  override fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr? {
    return when (name) {
      "forEachProperty" -> forEachProperty(context, call, target)
      "forEachParameter" -> {
        val (local, body, result) = parameterLambda(context, call, name)
        TExpr.ForEachParameter(
          parameter = local,
          body = body + result
        )
      }

      "mapParameters" -> {
        val (local, body, result) = parameterLambda(context, call, name)
        TExpr.MapParameters(
          parameter = local,
          statements = body,
          result = result
        )
      }

      else -> null
    }
  }

  private fun forEachProperty(context: ReadContext, call: IrCall, target: IrSimpleFunction): TExpr {
    val receiver = context.expr(call.arguments[target.extensionReceiverIndex]!!)
    val lambda = (call.arguments.last() as? IrFunctionExpression)?.function
      ?: fail(call, "forEachProperty() needs a lambda literal")
    val (nameParameter, valueParameter) = lambda.parameters.filter { it.kind == IrParameterKind.Regular }
    val scope = context.unrolled(lambda)
    val name = scope.declare(nameParameter.symbol)
    val value = scope.declare(valueParameter.symbol)
    // The implicit trailing `return@forEachProperty Unit` is just the end of the unrolled block.
    val (statements, trailingValue) = unrolledBody(lambda)
    val body = statements.map(scope::statement) + listOfNotNull(trailingValue?.let(scope::expr))
    return TExpr.ForEachProperty(
      receiver = receiver,
      name = name,
      value = value,
      body = body
    )
  }

  /** The lambda of forEachParameter / mapParameters: (its parameter, statements, trailing result). */
  private fun parameterLambda(
    context: ReadContext,
    call: IrCall,
    name: String,
  ): Triple<TValueSymbol, List<TExpr>, TExpr> {
    val lambda = (call.arguments.last() as? IrFunctionExpression)?.function
      ?: fail(call, "$name() needs a lambda literal")
    val parameter = lambda.parameters.single { it.kind == IrParameterKind.Regular }
    val scope = context.unrolled(lambda)
    val symbol = scope.declareTemplateParameter(parameter.symbol)
    val (statements, trailingValue) = unrolledBody(lambda)
    val body = statements.map(scope::statement)
    val result = trailingValue?.let(scope::expr) ?: TExpr.GetObject("kotlin/Unit", UNIT)
    return Triple(symbol, body, result)
  }

  /**
   * The body of a lambda that is unrolled at materialization (it has no `return@lambda` target any more): its
   * statements, and the value of its trailing `return@lambda` (implicit for an expression lambda), if any.
   */
  private fun unrolledBody(lambda: IrSimpleFunction): Pair<List<IrStatement>, IrExpression?> {
    val statements = (lambda.body as? IrBlockBody)?.statements.orEmpty()
    val trailingReturn = (statements.lastOrNull() as? IrReturn)
      ?.takeIf { it.returnTargetSymbol == lambda.symbol }

    return if (trailingReturn == null) {
      statements to null
    } else {
      statements.dropLast(1) to trailingReturn.value
    }
  }
}
