package beverc.compiler.read.element.call

import beverc.compiler.isBevercApi
import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.*

/** A function of the `beverc` package (`beverc-runtime`): an intrinsic, read by name. */
internal sealed class BevercApiReader : SpecialCallReader {
  final override fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
    return if (target.isBevercApi) {
      read(call, target, target.name.asString(), context)
    } else {
      null
    }
  }

  abstract fun read(call: IrCall, target: IrSimpleFunction, name: String, context: ReadContext): TExpr?
}
