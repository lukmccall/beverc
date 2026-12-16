package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** A block: a scope of its own. */
internal data object BlockReader : ElementReader<IrBlock>(IrBlock::class.java) {
  override fun read(element: IrBlock, context: ReadContext): TExpr {
    val scope = context.nested()
    return TExpr.Block(
      statements = element.statements.map(scope::statement),
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
      isComposite = false,
    )
  }
}
