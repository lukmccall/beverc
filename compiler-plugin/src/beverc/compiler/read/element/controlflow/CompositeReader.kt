package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** A block whose variables stay visible after it, e.g. the desugaring of `a[i] += 1`: no scope of its own. */
internal data object CompositeReader : ElementReader<IrComposite>(IrComposite::class.java) {
  override fun read(element: IrComposite, context: ReadContext): TExpr.Block {
    return TExpr.Block(
      statements = element.statements.map(context::statement),
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
      isComposite = true,
    )
  }
}
