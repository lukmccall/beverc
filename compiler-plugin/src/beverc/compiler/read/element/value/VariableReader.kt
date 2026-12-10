package beverc.compiler.read.element.value

import beverc.compiler.BevercNames
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * `val x = ...` / `var x = ...`, declared in the current scope; `val x = temporary(value)` is a compiler temporary
 * initialized with `value`.
 */
internal data object VariableReader : ElementReader<IrVariable>(IrVariable::class.java) {
  override fun read(element: IrVariable, context: ReadContext): TExpr.Variable {
    if (element.isLateinit) fail(element, "lateinit variables")
    if (element.isConst) fail(element, "const variables")
    val symbol = context.declare(element.symbol)
    val temporary = (element.initializer as? IrCall)
      ?.takeIf { it.symbol.owner.kotlinFqName == BevercNames.TEMPORARY_INTRINSIC }
    if (temporary != null && element.isVar) fail(element, "temporary() must initialize a `val`")
    return TExpr.Variable(
      symbol = symbol,
      type = context.type(element.type, element),
      isVar = element.isVar,
      origin = if (temporary != null) TExpr.Variable.TEMPORARY_ORIGIN
      else element.origin.toString().takeIf { it != IrDeclarationOrigin.DEFINED.toString() },
      initializer = (temporary?.arguments?.get(0) ?: element.initializer)?.let(context::expr),
    )
  }
}
