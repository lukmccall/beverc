package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrVariable

/** `val x = ...` / `var x = ...`, declared in the current scope. */
internal data object VariableReader : ElementReader<IrVariable>(IrVariable::class.java) {
  override fun read(element: IrVariable, context: ReadContext): TExpr.Variable {
    element.failIfTrue("lateinit variables") { isLateinit }
    element.failIfTrue("const variables") { isConst }

    val symbol = context.declare(element.symbol)
    val initializer = element.initializer?.let(context::expr)

    return TExpr.Variable(
      symbol = symbol,
      type = context.type(element.type, element),
      isVar = element.isVar,
      origin = element.origin.toString().takeIf { it != IrDeclarationOrigin.DEFINED.toString() },
      initializer = initializer,
    )
  }
}
