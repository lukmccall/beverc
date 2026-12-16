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
class ModelCodecTest {
  private fun roundTrip(model: ModelNode) = decodeModel(*encodeModel(model).toTypedArray())

  @Test
  fun `nodes without fields keep their identity semantics`() {
    for (singleton in listOf(TValueRef.Receiver, TTypeArgument.Star, TReturnTarget.Template)) {
      assertSame(singleton, roundTrip(singleton))
    }
    val lambda = TReturnTarget.Lambda()
    assertNotSame(lambda, roundTrip(lambda))
  }

  @Test
  fun `calls keep omitted arguments and a null origin`() {
    val callee = TCallee.Builtin("EQEQ", "0|r*,r*")
    val type = TType.This(false)
    val args = listOf(TExpr.GetValue(TValueRef.Receiver), null)
    val call = TExpr.Call(callee, listOf(type), args, type, null)
    assertEquals(call, roundTrip(call))
  }

  @Test
  fun `a list of non-null expressions rejects a null element`() {
    val chunk = encodeModel(TExpr.TypeArguments(emptyList())).single()
    // Replace the empty list's size with 1 followed by NULL. A packed byte is stored as its value plus one.
    val malformed = chunk.dropLast(1) + "\u0002\u0001"
    val error = assertFailsWith<IllegalStateException> { decodeModel(malformed) }
    assertContains(error.message.orEmpty(), "expected a node")
  }

  @Test
  fun `decoding rejects missing and extra fields`() {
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
  fun `a model must consume the entire input`() {
    val chunk = encodeModel(TLoopSymbol(null)).single()
    assertFailsWith<IllegalStateException> { decodeModel(chunk.dropLast(1)) }
    assertFailsWith<IllegalStateException> { decodeModel(chunk + "x") }
  }

  @Test
  fun `a symbol reference must follow its definition`() {
    // Version 2 with an empty string table and a reference to symbol 0.
    val error = assertFailsWith<IllegalStateException> { decodeModel("\u0003\u0001\u000a\u0001") }
    assertContains(error.message.orEmpty(), "unknown symbol index 0")
  }

  @Test
  fun `two local variables with the same name remain distinct`() {
    val x = TValueSymbol("x")
    val reads = listOf(x, x, TValueSymbol("x")).map { TExpr.GetValue(it) }
    val decoded = roundTrip(TExpr.Block(reads, TType.This(false), null, false)) as TExpr.Block
    val refs = decoded.statements.map { (it as TExpr.GetValue).ref }
    assertSame(refs[0], refs[1])
    assertNotSame(refs[0], refs[2])
  }

  @Test
  fun `return targets preserve singleton identity and distinguish independent lambda symbols`() {
    val first = TReturnTarget.Lambda()
    val value = TExpr.GetValue(TValueRef.Receiver)
    val returns = listOf(first, first, TReturnTarget.Lambda(), TReturnTarget.Template).map { TExpr.Return(it, value) }
    val block = TExpr.Block(returns, TType.This(false), null, false)
    val decoded = roundTrip(block) as TExpr.Block
    val targets = decoded.statements.map { (it as TExpr.Return).target }
    assertSame(targets[0], targets[1])
    assertNotSame(targets[0], targets[2])
    assertSame(TReturnTarget.Template, targets[3])
  }
}
