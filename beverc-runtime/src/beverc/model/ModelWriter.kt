package beverc.model

/** Each call writes one field for [ModelReader] to read in the same order. */
public interface ModelWriter {
  public fun write(value: Boolean)
  public fun write(value: Int)
  public fun write(value: String?)
  public fun write(value: Enum<*>)
  public fun write(value: ModelNode?)

  /** Writes a list as a single field. A null element represents an omitted call argument. */
  public fun writeList(values: List<ModelNode?>)
}
