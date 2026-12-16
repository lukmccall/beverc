package beverc.model

/** A node's companion reconstructs it from the fields written by [ModelNode.write]. Singletons return themselves. */
public interface ModelCreator<out T : ModelNode> {
  public fun read(reader: ModelReader): T
}

/** Reads the fields of one node in order. Nested nodes and shared symbols are resolved by the decoder. */
public abstract class ModelReader {
  public abstract fun readValue(): Any?

  /** Reads one field, accepting null only when [T] is nullable. */
  public inline fun <reified T> read(): T {
    val value = readValue()
    if (value !is T) unexpectedType(T::class.java, value)
    return value
  }

  /** Checks the element type as well as the list itself, including nullable call arguments. */
  public inline fun <reified T> readList(): List<T> {
    val values = read<List<*>>()
    for ((index, value) in values.withIndex()) {
      if (value !is T) unexpectedType(T::class.java, value, index)
    }
    @Suppress("UNCHECKED_CAST")
    return values as List<T>
  }

  @PublishedApi
  internal fun unexpectedType(expected: Class<*>, value: Any?, index: Int? = null): Nothing {
    val where = if (index == null) "" else " at list index $index"
    throw IllegalArgumentException("Expected ${expected.simpleName}$where, got ${value?.javaClass?.simpleName}")
  }
}
