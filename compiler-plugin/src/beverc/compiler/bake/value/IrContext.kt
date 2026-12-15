package beverc.compiler.bake.value

import beverc.compiler.bake.BakeEnvironment
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET

/**
 * Where a [Value] turns into IR: one function of the builder of a model, and the model's `symbols` array there (a
 * local of the builder, a parameter of a helper). A [Split] value turns into a new helper, `<builder>$0`,
 * `<builder>$1`, ..., with a nested context.
 */
internal class IrContext private constructor(
  val environment: BakeEnvironment,
  private val builder: Builder,
  private val symbols: IrValueDeclaration?,
) {
  /** The root context: the builder [builderName] of [file]. [symbols] is `null` when the model has none. */
  constructor(environment: BakeEnvironment, file: IrFile, builderName: String, symbols: IrValueDeclaration?) :
    this(environment, Builder(file, builderName, takesSymbols = symbols != null), symbols)

  /** Reads the `symbols` array. */
  fun symbols(): IrExpression {
    val array = symbols ?: error("a symbol outside of a builder")
    return IrGetValueImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, array.type, array.symbol)
  }

  /** A call of a new helper function of the builder, which returns the [type] value that [body] creates. */
  fun helper(type: IrType, body: (IrContext) -> IrExpression): IrExpression {
    val name = "${builder.name}$${builder.helpers++}"
    val helper = environment.function(builder.file, name, type, builder.takesSymbols) { _, parameter ->
      emptyList<IrStatement>() to body(IrContext(environment, builder, parameter))
    }
    return environment.call(helper.symbol, helper.returnType, SYNTHETIC_OFFSET, SYNTHETIC_OFFSET).apply {
      if (symbols != null) arguments[0] = symbols()
    }
  }

  /** The builder function of a model; its helpers take `symbols` when it has them. */
  private class Builder(val file: IrFile, val name: String, val takesSymbols: Boolean) {
    var helpers = 0
  }
}
