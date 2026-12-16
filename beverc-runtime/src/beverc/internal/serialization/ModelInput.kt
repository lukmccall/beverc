package beverc.internal.serialization

internal class ModelInput(bytes: ByteArray) {
  private val input = bytes.inputStream()
  private val strings: Array<String>

  init {
    val version = byte()
    if (version != VERSION) {
      invalidModel("the model has format version $version, this runtime reads version $VERSION")
    }
    strings = Array(length()) { input.readNBytes(length()).decodeToString() }
  }

  fun byte(): Int {
    return input.readByte()
  }

  fun int(): Int {
    return input.readSignedVarint()
  }

  fun string(): String {
    val index = input.readVarint()
    return strings.getOrNull(index)
      ?: invalidModel("unknown string index $index")
  }

  // Every entry of a string table or list occupies at least one byte.
  fun length(): Int {
    val size = input.readVarint()
    if (size !in 0..input.available()) {
      invalidModel("invalid length $size")
    }
    return size
  }

  fun checkEnd() {
    val remaining = input.available()
    if (remaining != 0) {
      invalidModel("$remaining bytes after the model")
    }
  }
}
