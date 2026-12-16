package beverc.model

/**
 * The captured **shape** of a `@Shape` class: the declarations (class, supertypes, constructors, member
 * signatures) a plugin generates in FIR, without bodies. Bodies are the IR phase's job (templates).
 *
 * Types use the same [TType] model as templates; [TType.TypeParameter] refers to the shape's own type
 * parameters, which are substituted when the shape is used (see `beverc.fir.bind`), and [TType.This] is the
 * generated class.
 */
public class ClassShape(
  public val name: String,
  public val kind: TClassKind,
  public val visibility: TVisibility,
  /** `open class` shapes generate open classes; every other class shape generates a final class. */
  public val isOpen: Boolean,
  public val typeParameters: List<TTypeParameter>,
  /** Declared supertypes, without the implicit `kotlin.Any`. */
  public val supertypes: List<TType>,
  public val constructors: List<ConstructorShape>,
  public val members: List<MemberShape>,
) : ModelNode {
  override fun write(writer: ModelWriter) {
    writer.write(name)
    writer.write(kind)
    writer.write(visibility)
    writer.write(isOpen)
    writer.writeList(typeParameters)
    writer.writeList(supertypes)
    writer.writeList(constructors)
    writer.writeList(members)
  }

  public companion object CREATOR : ModelCreator<ClassShape> {
    override fun read(reader: ModelReader): ClassShape = ClassShape(
      name = reader.read(),
      kind = reader.read(),
      visibility = reader.read(),
      isOpen = reader.read(),
      typeParameters = reader.readList(),
      supertypes = reader.readList(),
      constructors = reader.readList(),
      members = reader.readList(),
    )
  }

  /** Names of the members in declaration order (constructors excluded). */
  public val memberNames: List<String> get() = members.map { it.name }.distinct()

  public fun membersNamed(name: String): List<MemberShape> = members.filter { it.name == name }

  override fun toString(): String = "ClassShape($name, ${members.size} members)"

}

public enum class TClassKind { CLASS, INTERFACE, OBJECT }

public enum class TModality { FINAL, OPEN, ABSTRACT }

public class ConstructorShape(
  public val visibility: TVisibility,
  public val isPrimary: Boolean,
  public val parameters: List<TParameter>,
) : ModelNode {
  override fun write(writer: ModelWriter) {
    writer.write(visibility)
    writer.write(isPrimary)
    writer.writeList(parameters)
  }

  public companion object CREATOR : ModelCreator<ConstructorShape> {
    override fun read(reader: ModelReader): ConstructorShape = ConstructorShape(
      visibility = reader.read(),
      isPrimary = reader.read(),
      parameters = reader.readList(),
    )
  }
}

/** A member signature. [modality] is the one declared in the shape (see `beverc.fir` for how it maps). */
public sealed class MemberShape : ModelNode {
  public abstract val name: String
  public abstract val visibility: TVisibility
  public abstract val modality: TModality
  public abstract val isOverride: Boolean

  public class Property(
    override val name: String,
    override val visibility: TVisibility,
    override val modality: TModality,
    override val isOverride: Boolean,
    public val type: TType,
    public val isVar: Boolean,
  ) : MemberShape() {
    override fun write(writer: ModelWriter) {
      writer.write(name)
      writer.write(visibility)
      writer.write(modality)
      writer.write(isOverride)
      writer.write(type)
      writer.write(isVar)
    }

    public companion object CREATOR : ModelCreator<Property> {
      override fun read(reader: ModelReader): Property = Property(
        name = reader.read(),
        visibility = reader.read(),
        modality = reader.read(),
        isOverride = reader.read(),
        type = reader.read(),
        isVar = reader.read(),
      )
    }
  }

  public class Function(
    override val name: String,
    override val visibility: TVisibility,
    override val modality: TModality,
    override val isOverride: Boolean,
    public val isOperator: Boolean,
    public val isInfix: Boolean,
    public val isExternal: Boolean,
    public val receiverType: TType?,
    /** A parameter with [TParameter.isSplice] marks where plugin-supplied parameters are inserted. */
    public val parameters: List<TParameter>,
    public val returnType: TType,
  ) : MemberShape() {
    override fun write(writer: ModelWriter) {
      writer.write(name)
      writer.write(visibility)
      writer.write(modality)
      writer.write(isOverride)
      writer.write(isOperator)
      writer.write(isInfix)
      writer.write(isExternal)
      writer.write(receiverType)
      writer.writeList(parameters)
      writer.write(returnType)
    }

    public companion object CREATOR : ModelCreator<Function> {
      override fun read(reader: ModelReader): Function = Function(
        name = reader.read(),
        visibility = reader.read(),
        modality = reader.read(),
        isOverride = reader.read(),
        isOperator = reader.read(),
        isInfix = reader.read(),
        isExternal = reader.read(),
        receiverType = reader.read(),
        parameters = reader.readList(),
        returnType = reader.read(),
      )
    }
  }
}
