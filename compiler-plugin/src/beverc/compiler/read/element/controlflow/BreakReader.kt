package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrBreak

internal data object BreakReader : ElementReader<IrBreak>(IrBreak::class.java) {
  override fun read(element: IrBreak, context: ReadContext): TExpr.Break {
    val loop = (context.loop(element.loop)
      ?: fail(element, "break outside of the template"))

    return TExpr.Break(loop)
  }
}
