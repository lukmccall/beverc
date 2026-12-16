package beverc.model

import beverc.BevercInternalApi
import beverc.internal.decodeModel
import beverc.internal.encodeModel
import beverc.model.expr.TExpr
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(BevercInternalApi::class)
class ModelCreatorTest {
  private class Fields(vararg fields: Any?) : ModelReader() {
    private val values = fields.iterator()

    override fun readValue(): Any? = values.next()
  }

  @Test
  fun `a creator reads ordered fields including omitted call arguments`() {
    val callee = TCallee.Builtin("EQEQ", "0|r*,r*")
    val type = TType.This(false)
    val args = listOf(TExpr.GetValue(TValueRef.Receiver), null)
    val call = TExpr.Call.read(Fields(callee, listOf(type), args, type, null))
    assertEquals(TExpr.Call(callee, listOf(type), args, type, null), call)
  }

  @Test
  fun `a creator rejects a null element in a list of statements`() {
    val error = assertFailsWith<IllegalArgumentException> {
      TExpr.Block.read(Fields(listOf(null), TType.This(false), null, false))
    }
    assertContains(error.message.orEmpty(), "list index 0")
  }

  @Test
  fun `a creator must consume exactly the fields of its own node`() {
    // The last two bytes are the field count and the null label. Each byte is stored as its value plus one.
    val chunk = encodeModel(TLoopSymbol(null)).single()
    for (count in listOf(0, 2)) {
      val malformed = chunk.dropLast(2) + (count + 1).toChar() + chunk.last()
      val error = assertFailsWith<IllegalStateException> { decodeModel(malformed) }
      assertContains(error.message.orEmpty(), "TLoopSymbol")
      assertContains(error.message.orEmpty(), "$count fields")
    }
  }

  @Test
  fun `return targets preserve singleton identity and distinguish independent lambda symbols`() {
    val first = TReturnTarget.Lambda()
    val value = TExpr.GetValue(TValueRef.Receiver)
    val returns = listOf(first, first, TReturnTarget.Lambda(), TReturnTarget.Template).map { TExpr.Return(it, value) }
    val block = TExpr.Block(returns, TType.This(false), null, false)
    val decoded = decodeModel(*encodeModel(block).toTypedArray()) as TExpr.Block
    val targets = decoded.statements.map { (it as TExpr.Return).target }
    assertSame(targets[0], targets[1])
    assertNotSame(targets[0], targets[2])
    assertSame(TReturnTarget.Template, targets[3])
  }
}
