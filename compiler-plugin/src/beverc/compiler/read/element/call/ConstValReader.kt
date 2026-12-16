package beverc.compiler.read.element.call

import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst

/** A `const val` (of the plugin module or a library) is inlined: its value is known now. */
internal data object ConstValReader : SpecialCallReader {
  override fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
    val property = target.correspondingPropertySymbol?.owner
      ?: return null

    if (!property.isConst || property.getter != target) {
      return null
    }

    val initializer = property.backingField?.initializer?.expression as? IrConst
      ?: return null

    return context.expr(initializer)
  }
}
