package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/**
 * `while` / `do-while`; `for` loops arrive desugared into `while`. The loop is a scope: its condition and body see it
 * (for `break` and `continue`), and a do-while condition sees the variables its body declares.
 */
internal data object LoopReader : ElementReader<IrLoop>(IrLoop::class.java) {
  override fun read(element: IrLoop, context: ReadContext): TExpr.Loop {
    val scope = context.nested()
    val symbol = scope.declareLoop(element)
    val isDoWhile = element is IrDoWhileLoop
    // Read in the same order as the materializer re-creates locals (do-while bodies come first).
    val body: TExpr?
    val condition: TExpr
    if (isDoWhile) {
      body = element.body?.let(scope::expr)
      condition = scope.expr(element.condition)
    } else {
      condition = scope.expr(element.condition)
      body = element.body?.let(scope::expr)
    }
    return TExpr.Loop(symbol, isDoWhile, condition, body, element.origin?.debugName)
  }
}
