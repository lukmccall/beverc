package beverc.compiler.intrinsics

import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression

/** A function of `beverc-runtime` whose calls the plugin rewrites in the plugin module. */
internal sealed interface Intrinsic {
  fun isCalledBy(callee: IrSimpleFunction): Boolean

  /**
   * The code in place of [call] of [callee], in [context]; [call] itself when it is left alone (e.g. after an
   * error).
   */
  fun lower(call: IrCall, callee: IrSimpleFunction, context: IntrinsicContext): IrExpression

  /**
   * Checks a callable [reference] to [target], in [context]. A reference is not a call, so the plugin cannot
   * rewrite it: the runtime function it refers to throws. Each intrinsic reports the references it cannot allow.
   */
  fun checkReference(reference: IrExpression, target: IrSimpleFunction, context: IntrinsicContext)

  companion object {
    val ALL: List<Intrinsic> = listOf(ShapeIntrinsic, SupertypesIntrinsic, TemplateIntrinsic)

    /** The intrinsic [function] is, or `null` when it is an ordinary function. */
    fun of(function: IrSimpleFunction): Intrinsic? = ALL.firstOrNull { it.isCalledBy(function) }
  }
}
