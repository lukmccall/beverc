package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrContinue

internal data object ContinueReader : ElementReader<IrContinue>(IrContinue::class.java) {
  override fun read(element: IrContinue, context: ReadContext): TExpr.Continue {
    val loop = (context.loop(element.loop)
      ?: fail(element, "continue outside of the template"))

    return TExpr.Continue(loop)
  }
}
