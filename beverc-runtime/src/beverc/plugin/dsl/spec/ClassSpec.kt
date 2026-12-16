package beverc.plugin.dsl.spec

import beverc.fir.BoundShape
import beverc.fir.bind
import beverc.plugin.dsl.GeneratedClassBuilder
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.selection.ClassInfo
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/** The shape and bodies for one class, captured when its DSL block finishes. */
internal sealed class ClassSpec(builder: GeneratedClassBuilder) {
  val shape = builder.shape
  val key = builder.key
  private val typeArguments = builder.typeArguments
  val constructorBody = builder.constructorBody
  val propertyInitializers = builder.propertyInitializers.toMap()
  val functionBodies = builder.functionBodies.toMap()

  fun bind(context: MemberContext): BoundShape {
    return shape.bind(context.typeArguments())
  }

  class Nested(val name: Name, builder: GeneratedClassBuilder) : ClassSpec(builder)
  class Companion(builder: GeneratedClassBuilder) : ClassSpec(builder)

  class TopLevel(
    val packageFqName: FqName,
    private val name: (ClassInfo) -> String,
    builder: GeneratedClassBuilder,
  ) : ClassSpec(builder) {
    fun classId(owner: ClassInfo): ClassId {
      return ClassId(packageFqName, Name.identifier(name(owner)))
    }
  }
}
