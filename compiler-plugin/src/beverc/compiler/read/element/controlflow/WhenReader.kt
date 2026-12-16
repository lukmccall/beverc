package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrElseBranch
import org.jetbrains.kotlin.ir.expressions.IrWhen

/** `when`, `if`, `&&`, `||`, `?:`, ... */
internal data object WhenReader : ElementReader<IrWhen>(IrWhen::class.java) {
  override fun read(element: IrWhen, context: ReadContext): TExpr.When {
    val branches = element.branches.map {
      TExpr.Branch(
        condition = context.expr(it.condition),
        result = context.expr(it.result),
        isElse = it is IrElseBranch
      )
    }

    return TExpr.When(
      branches = branches,
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
    )
  }
}
