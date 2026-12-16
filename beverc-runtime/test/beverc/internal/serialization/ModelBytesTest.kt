package beverc.internal.serialization

import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModelBytesTest {
  @Test
  fun `the string table stores each UTF-8 string once in first-use order`() {
    val output = ModelOutput()
    output.string("é")
    output.string("")
    output.string("é")
    val bytes = output.finish()
    // Version, two strings (two UTF-8 bytes and zero bytes), then their indexes.
    assertContentEquals(byteArrayOf(VERSION.toByte(), 2, 2, 0xC3.toByte(), 0xA9.toByte(), 0, 0, 1, 0), bytes)

    val input = ModelInput(bytes)
    assertEquals("é", input.string())
    assertEquals("", input.string())
    assertEquals("é", input.string())
    input.checkEnd()
  }

  @Test
  fun `signed integers round trip across byte boundaries`() {
    val values = listOf(Int.MIN_VALUE, -8193, -8192, -65, -64, -1, 0, 1, 63, 64, 8191, 8192, Int.MAX_VALUE)
    val output = ModelOutput()
    values.forEach(output::int)
    val input = ModelInput(output.finish())
    for (value in values) assertEquals(value, input.int())
    input.checkEnd()
  }

  @Test
  fun `truncated and overflowing varints fail`() {
    val more = 0x80.toByte()
    assertFailsWith<SerializationException> { byteArrayOf(more).inputStream().readVarint() }
    assertFailsWith<SerializationException> { byteArrayOf(more, more, more, more, 0x10).inputStream().readVarint() }
  }

  @Test
  fun `invalid string lengths and indexes fail`() {
    assertFailsWith<SerializationException> { ModelInput(byteArrayOf(VERSION.toByte(), 1, 2, 65)) }
    assertFailsWith<SerializationException> { ModelInput(byteArrayOf(VERSION.toByte(), 0, 0)).string() }
  }
}
