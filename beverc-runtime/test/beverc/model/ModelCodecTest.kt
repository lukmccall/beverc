package beverc.model

import beverc.BevercInternalApi
import beverc.internal.decodeModel
import beverc.internal.encodeModel
import beverc.internal.serialization.BevercFormat
import beverc.model.expr.TExpr
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.PairSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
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
    val expression = TExpr.serializer()
    val bytes = BevercFormat.encodeToByteArray(ListSerializer(expression.nullable), listOf(null))
    assertFailsWith<SerializationException> {
      BevercFormat.decodeFromByteArray(ListSerializer(expression), bytes)
    }
  }

  // A concrete node starts with a signed field count or a reference to a symbol.
  private fun invalidLoopSymbol(header: Int): String {
    val bytes = BevercFormat.encodeToByteArray(Int.serializer(), header)
    val error = assertFailsWith<SerializationException> {
      BevercFormat.decodeFromByteArray(TLoopSymbol.serializer(), bytes)
    }
    return error.message.orEmpty()
  }

  @Test
  fun `decoding rejects missing and extra fields`() {
    for (count in listOf(0, 2)) {
      assertContains(invalidLoopSymbol(count), "TLoopSymbol has $count fields, expected 1")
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
    assertContains(invalidLoopSymbol(-1), "unknown symbol index 0")
  }

  @Test
  fun `a reference cannot change the type of a symbol`() {
    val x = TValueSymbol("x")
    val value = TValueSymbol.serializer()
    val bytes = BevercFormat.encodeToByteArray(PairSerializer(value, value), x to x)
    val error = assertFailsWith<SerializationException> {
      BevercFormat.decodeFromByteArray(PairSerializer(value, TLoopSymbol.serializer()), bytes)
    }
    assertContains(error.message.orEmpty(), "expected beverc.model.TLoopSymbol, got beverc.model.TValueSymbol")
  }

  @Test
  fun `references preserve identity across multi-byte symbol indexes`() {
    val symbols = List(130) { TValueSymbol("x$it") }
    val reads = (symbols + symbols.reversed()).map { TExpr.GetValue(it) }
    val decoded = roundTrip(TExpr.Block(reads, TType.This(false), null, false)) as TExpr.Block
    val refs = decoded.statements.map { (it as TExpr.GetValue).ref }
    for (i in symbols.indices) assertSame(refs[i], refs[refs.lastIndex - i])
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
