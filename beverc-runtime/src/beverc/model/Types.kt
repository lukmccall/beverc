package beverc.model

import kotlinx.serialization.Serializable

@Serializable
public sealed class TType : ModelNode {
  public abstract val isNullable: Boolean

  /** A class type. [classId] uses the `ClassId.asString()` format, e.g. `kotlin/collections/List`. */
  @Serializable
  public data class Class(
    val classId: String,
    val arguments: List<TTypeArgument>,
    override val isNullable: Boolean,
  ) : TType()

  /** A reference to the template function's own type parameter, by index. */
  @Serializable
  public data class TypeParameter(
    val index: Int,
    override val isNullable: Boolean
  ) : TType()

  /** The class the declaration is generated into; see [beverc.This]. */
  @Serializable
  public data class This(
    override val isNullable: Boolean
  ) : TType()

  /**
   * A class known by its fully qualified name only (from a named [beverc.Mirror]); resolved in the target
   * compilation, see [ClassNames.classIdCandidates].
   */
  @Serializable
  public data class Named(
    val fqName: String,
    val arguments: List<TTypeArgument>,
    override val isNullable: Boolean
  ) :
    TType()

  /** [beverc.Dynamic]: a value whose class is only known in the target compilation. */
  @Serializable
  public data class Dynamic(
    override val isNullable: Boolean
  ) : TType()
}

@Serializable
public sealed class TTypeArgument : ModelNode {
  @Serializable
  public data object Star : TTypeArgument()

  @Serializable
  public data class Projection(
    val variance: TVariance,
    val type: TType
  ) : TTypeArgument()
}
