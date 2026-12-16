package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrReturn

/** `return x` / `return@label x`, to the template function or to a lambda in scope. */
internal data object ReturnReader : ElementReader<IrReturn>(IrReturn::class.java) {
  override fun read(element: IrReturn, context: ReadContext): TExpr {
    if (context.isUnrolled(element.returnTargetSymbol)) {
      fail(element, "return@forEachProperty (the block is unrolled once per property); use if/else instead")
    }

    val target = context.returnTarget(element.returnTargetSymbol)
      ?: fail(element, "non-local return")

    return TExpr.Return(
      target = target,
      value = context.expr(element.value)
    )
  }
}
