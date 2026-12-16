package beverc.model

public sealed class TType : ModelNode {
  public abstract val isNullable: Boolean

  /** A class type. [classId] uses the `ClassId.asString()` format, e.g. `kotlin/collections/List`. */
  public data class Class(
    val classId: String,
    val arguments: List<TTypeArgument>,
    override val isNullable: Boolean,
  ) : TType() {
    override fun write(writer: ModelWriter) {
      writer.write(classId)
      writer.writeList(arguments)
      writer.write(isNullable)
    }

    public companion object CREATOR : ModelCreator<Class> {
      override fun read(reader: ModelReader): Class = Class(
        classId = reader.read(),
        arguments = reader.readList(),
        isNullable = reader.read(),
      )
    }
  }

  /** A reference to the template function's own type parameter, by index. */
  public data class TypeParameter(val index: Int, override val isNullable: Boolean) : TType() {
    override fun write(writer: ModelWriter) {
      writer.write(index)
      writer.write(isNullable)
    }

    public companion object CREATOR : ModelCreator<TypeParameter> {
      override fun read(reader: ModelReader): TypeParameter =
        TypeParameter(index = reader.read(), isNullable = reader.read())
    }
  }

  /** The class the declaration is generated into; see [beverc.This]. */
  public data class This(override val isNullable: Boolean) : TType() {
    override fun write(writer: ModelWriter) {
      writer.write(isNullable)
    }

    public companion object CREATOR : ModelCreator<This> {
      override fun read(reader: ModelReader): This = This(isNullable = reader.read())
    }
  }

  /**
   * A class known by its fully qualified name only (from a named [beverc.Mirror]); resolved in the target
   * compilation, see [ClassNames.classIdCandidates].
   */
  public data class Named(val fqName: String, val arguments: List<TTypeArgument>, override val isNullable: Boolean) :
    TType() {
    override fun write(writer: ModelWriter) {
      writer.write(fqName)
      writer.writeList(arguments)
      writer.write(isNullable)
    }

    public companion object CREATOR : ModelCreator<Named> {
      override fun read(reader: ModelReader): Named = Named(
        fqName = reader.read(),
        arguments = reader.readList(),
        isNullable = reader.read(),
      )
    }
  }

  /** [beverc.Dynamic]: a value whose class is only known in the target compilation. */
  public data class Dynamic(override val isNullable: Boolean) : TType() {
    override fun write(writer: ModelWriter) {
      writer.write(isNullable)
    }

    public companion object CREATOR : ModelCreator<Dynamic> {
      override fun read(reader: ModelReader): Dynamic = Dynamic(isNullable = reader.read())
    }
  }
}

public sealed class TTypeArgument : ModelNode {
  public data object Star : TTypeArgument(), ModelCreator<Star> {
    override fun write(writer: ModelWriter) {}

    override fun read(reader: ModelReader): Star = this
  }

  public data class Projection(val variance: TVariance, val type: TType) : TTypeArgument() {
    override fun write(writer: ModelWriter) {
      writer.write(variance)
      writer.write(type)
    }

    public companion object CREATOR : ModelCreator<Projection> {
      override fun read(reader: ModelReader): Projection =
        Projection(variance = reader.read(), type = reader.read())
    }
  }
}
