package beverc.model

import beverc.model.expr.TExpr
import kotlin.test.Test
import kotlin.test.assertEquals

/** Records one node's fields without traversing its children or encoding them. */
internal fun ModelNode.recordedFields(): List<Any?> {
  val fields = mutableListOf<Any?>()
  write(object : ModelWriter {
    override fun write(value: Boolean) { fields.add(value) }
    override fun write(value: Int) { fields.add(value) }
    override fun write(value: String?) { fields.add(value) }
    override fun write(value: Enum<*>) { fields.add(value) }
    override fun write(value: ModelNode?) { fields.add(value) }
    override fun writeList(values: List<ModelNode?>) { fields.add(values) }
  })
  return fields
}

class ModelWriterTest {
  @Test
  fun `a call writes lists as single fields and keeps omitted arguments and a null origin`() {
    val callee = TCallee.Builtin("EQEQ", "0|r*,r*")
    val type = TType.This(false)
    val args = listOf(TExpr.GetValue(TValueRef.Receiver), null)
    val call = TExpr.Call(callee, listOf(type), args, type, null)
    assertEquals(listOf(callee, listOf(type), args, type, null), call.recordedFields())
  }

  @Test
  fun `nodes without fields write nothing`() {
    for (node in listOf(TValueRef.Receiver, TTypeArgument.Star, TReturnTarget.Template, TReturnTarget.Lambda())) {
      assertEquals(emptyList(), node.recordedFields())
    }
  }
}
