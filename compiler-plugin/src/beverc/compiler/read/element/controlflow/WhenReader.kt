package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** `when`, `if`, `&&`, `||`, `?:`, ... */
internal data object WhenReader : ElementReader<IrWhen>(IrWhen::class.java) {
  override fun read(element: IrWhen, context: ReadContext) = TExpr.When(
    element.branches.map {
      TExpr.Branch(context.expr(it.condition), context.expr(it.result), isElse = it is IrElseBranch)
    },
    context.type(element.type, element),
    element.origin?.debugName,
  )
}
