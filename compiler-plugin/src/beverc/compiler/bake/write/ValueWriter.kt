package beverc.compiler.bake.write

import beverc.compiler.bake.BakeEnvironment
import beverc.compiler.bake.value.Construct
import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.SymbolRef
import beverc.compiler.bake.value.Value
import beverc.model.ModelNode
import beverc.model.ModelSymbol
import beverc.model.ModelWriter
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.primaryConstructor
import java.util.*

/**
 * Turns each node into a call of its class's primary constructor, with the fields it writes as arguments: a
 * [FieldWriter] writes each field. A [ModelSymbol] becomes a [SymbolRef]; its constructor call goes into [symbols],
 * once.
 */
internal class ValueWriter(private val environment: BakeEnvironment) : ModelWriter<Value> {
  private val indexes = IdentityHashMap<ModelSymbol, Int>()
  val symbols = mutableListOf<Value>()

  override fun node(node: ModelNode, tag: String, vararg fields: Any?): Value {
    if (node !is ModelSymbol) return construct(node, fields)
    val index = indexes.getOrPut(node) { symbols.size.also { symbols += construct(node, fields) } }
    return SymbolRef(symbols[index].type, index)
  }

  private fun construct(node: ModelNode, fields: Array<out Any?>): Value {
    val irClass = environment.irClass(node.javaClass)
    val type = irClass.defaultType
    if (irClass.kind == ClassKind.OBJECT) {
      if (fields.isNotEmpty()) environment.mismatch("${irClass.name} is an object, but its node writes fields")
      return Leaf(type) { s, e -> IrGetObjectValueImpl(s, e, type, irClass.symbol) }
    }
    val constructor = irClass.primaryConstructor ?: environment.mismatch("${irClass.name} has no primary constructor")
    val parameters = constructor.parameters
    if (parameters.size != fields.size) {
      environment.mismatch(
        "the constructor of ${irClass.name} has ${parameters.size} parameters, its node writes ${fields.size}",
      )
    }
    val arguments = parameters.zip(fields).mapTo(ArrayList()) { (parameter, field) ->
      FieldContext(environment, this, irClass, parameter).field(field, parameter.type)
    }
    return Construct(type, constructor.symbol, arguments)
  }
}
