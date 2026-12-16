package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.element.value.VariableReader
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrTry

/** `try { } catch (e: E) { } finally { }`. Each catch is a scope that declares its parameter. */
internal data object TryReader : ElementReader<IrTry>(IrTry::class.java) {
  override fun read(element: IrTry, context: ReadContext): TExpr.Try {
    val catches = element.catches.map {
      val scope = context.nested()
      TExpr.Catch(
        parameter = VariableReader.read(it.catchParameter, scope),
        result = scope.expr(it.result)
      )
    }
    val finallyExpression = element.finallyExpression?.let(context::expr)

    return TExpr.Try(
      tryResult = context.expr(element.tryResult),
      catches = catches,
      finallyExpression = finallyExpression,
      type = context.type(element.type, element),
    )
  }
}
