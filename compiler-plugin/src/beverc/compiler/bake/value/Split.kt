package beverc.compiler.bake.value

import org.jetbrains.kotlin.ir.expressions.IrExpression

/** [value], built by a helper function of its own. */
internal class Split(private val value: Value) : Value(value.type) {
  override fun emit(context: EmitContext): IrExpression = context.helper(type) { value.emit(it) }
}
