package beverc.internal.serialization

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

internal fun ByteArrayInputStream.readByte(): Int {
  val value = read()
  if (value < 0) {
    invalidModel("the model ends early")
  }
  return value
}

// A varint uses seven bits per byte. The high bit signals another byte.
internal fun ByteArrayOutputStream.writeVarint(value: Int) {
  var rest = value
  while (rest !in 0..0x7F) {
    write((rest and 0x7F) or 0x80)
    rest = rest ushr 7
  }
  write(rest)
}

internal fun ByteArrayInputStream.readVarint(): Int {
  var value = 0
  var shift = 0
  while (true) {
    val part = readByte()
    if (shift == 28 && part > 0x0F) {
      invalidModel("varint exceeds 32 bits")
    }
    value = value or ((part and 0x7F) shl shift)
    if (part < 0x80) {
      return value
    }
    shift += 7
  }
}

// Zigzag keeps small signed integers compact, including negative symbol references.
internal fun ByteArrayOutputStream.writeSignedVarint(value: Int) {
  writeVarint((value shl 1) xor (value shr 31))
}

internal fun ByteArrayInputStream.readSignedVarint(): Int {
  val bits = readVarint()
  return (bits ushr 1) xor -(bits and 1)
}
