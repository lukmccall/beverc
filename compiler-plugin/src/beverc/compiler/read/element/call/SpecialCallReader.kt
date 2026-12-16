package beverc.compiler.read.element.call

import beverc.compiler.read.element.ReadContext
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall

/**
 * Reads one kind of special call in a template: a beverc intrinsic or a mirror member. These calls do not become a
 * [TExpr.Call] of the target; each reader turns them into the model node that the materializer resolves.
 */
internal sealed interface SpecialCallReader {
  /** The model of [call] (of the resolved function [target]), or `null` when this reader does not handle it. */
  fun read(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr?

  companion object {
    /** In the order they are tried. */
    val ALL: List<SpecialCallReader> = listOf(
      ConstValReader,
      TemplateParameterReader,
      TargetFunctionReader,
      UnrolledBlockReader,
      MirrorInstanceReader,
      HandleReader,
      ByNameReader,
      MirrorMemberReader,
    )

    fun readSpecial(call: IrCall, target: IrSimpleFunction, context: ReadContext): TExpr? {
      for (reader in ALL) {
        val expr = reader.read(call, target, context)
        if (expr != null) {
          return expr
        }
      }
      return null
    }
  }
}
