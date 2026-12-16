package beverc.internal.serialization

import java.io.ByteArrayOutputStream

internal class ModelOutput {
  private val strings = linkedMapOf<String, Int>()
  private val body = ByteArrayOutputStream()

  fun byte(value: Int) {
    body.write(value)
  }

  fun int(value: Int) {
    body.writeSignedVarint(value)
  }

  fun length(size: Int) {
    body.writeVarint(size)
  }

  fun string(value: String) {
    body.writeVarint(strings.getOrPut(value) { strings.size })
  }

  fun finish(): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(VERSION)
    out.writeVarint(strings.size)
    for (string in strings.keys) {
      val bytes = string.encodeToByteArray()
      out.writeVarint(bytes.size)
      out.write(bytes)
    }
    body.writeTo(out)
    return out.toByteArray()
  }
}
