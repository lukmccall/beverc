package beverc.compiler.bake.write

import beverc.compiler.bake.value.Value
import beverc.model.ModelNode
import org.jetbrains.kotlin.ir.types.IrType

/** A nested node: the [ValueWriter] writes it. */
internal data object NodeFieldWriter : FieldWriter<ModelNode>(ModelNode::class.java) {
  override fun write(value: ModelNode, expected: IrType, context: FieldContext): Value {
    val node = value.write(context.writer)
    context.check(context.fits(node.type, expected), value)
    return node
  }
}
