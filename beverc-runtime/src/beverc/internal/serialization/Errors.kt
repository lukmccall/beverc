package beverc.internal.serialization

import kotlinx.serialization.SerializationException

internal fun invalidModel(message: String): Nothing {
  throw SerializationException(message)
}
