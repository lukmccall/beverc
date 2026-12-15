package beverc.compiler.handlers

import beverc.BevercInternalApi
import beverc.internal.decodeModel
import beverc.model.ModelNode
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.FqName

/**
 * Reads back a model the beverc plugin baked (see `beverc.compiler.bake.ModelBaker`): a builder,
 * `beverc$model$<n>()`, calls `decodeModel(<chunks>)` once, so its string constants decode with the runtime's
 * decoder. A model that does not read back the same as it was captured fails the dump comparison.
 */
@OptIn(BevercInternalApi::class)
object GeneratedModelReader {
  /** Name prefix of the generated functions: `beverc$model$0` decodes a model. */
  private const val PREFIX = "beverc\$model\$"
  private val BUILDER = Regex(Regex.escape(PREFIX) + "\\d+")

  val BIND_LAMBDA: FqName = FqName("beverc.internal.bindLambdaTemplate")
  private val DECODE_MODEL = FqName("beverc.internal.decodeModel")

  /** Whether [function] is a builder of a model. */
  fun isGenerated(function: IrFunction): Boolean = function.name.asString().startsWith(PREFIX)

  /** Whether [call] calls a builder of a model. */
  fun isBuilderCall(call: IrCall): Boolean = BUILDER.matches(call.symbol.owner.name.asString())

  /** The model that [expression], a call of a builder, returns. */
  fun read(expression: IrExpression): ModelNode {
    val call = expression as? IrCall
    if (call == null || !isBuilderCall(call)) unexpected(expression)
    val builder = call.symbol.owner
    val decodes = mutableListOf<IrCall>()
    builder.acceptChildrenVoid(object : IrVisitorVoid() {
      override fun visitElement(element: IrElement) {
        if (element is IrCall && element.symbol.owner.kotlinFqName == DECODE_MODEL) decodes += element
        element.acceptChildrenVoid(this)
      }
    })
    val decode = decodes.singleOrNull() ?: unexpected(builder)
    val chunks = (decode.arguments.single() as IrVararg).elements.map { ((it as IrConst).value as String) }
    return decodeModel(*chunks.toTypedArray())
  }

  private fun unexpected(element: IrElement): Nothing =
    error("Unexpected IR in a generated model: ${element.render()}")
}
