package beverc.plugin.dsl

import beverc.fir.BoundShape
import beverc.fir.bind
import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.MemberShape
import beverc.plugin.selection.ClassInfo
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * Supplies IR bodies for members declared by a shape. [MembersBuilder.nestedClass],
 * [MembersBuilder.companion] and [MembersBuilder.topLevelClass] share this builder.
 */
@BevercDsl
public class GeneratedClassBuilder internal constructor(private val shape: ClassShape) {
  private var constructorBody: (IrClassContext.() -> FunctionTemplate?)? = null
  private val properties = LinkedHashMap<String, IrClassContext.() -> FunctionTemplate>()
  private val functions = LinkedHashMap<String, IrClassContext.() -> FunctionTemplate>()

  /**
   * The statements the generated constructors run after `super()` and the instance initializers. Without it,
   * constructors only do that.
   */
  public fun constructorBody(template: IrClassContext.() -> FunctionTemplate?) {
    constructorBody = template
  }

  /** Initializes the shape's property [name] with [template] (and gives it the default getter). */
  public fun property(name: String, template: FunctionTemplate) {
    property(name) { template }
  }

  /** [property] with a template created per class (e.g. a lambda capturing values). */
  public fun property(name: String, template: IrClassContext.() -> FunctionTemplate) {
    requireMember<MemberShape.Property>(name, "property")
    properties[name] = template
  }

  /** Fills the body of the shape's function [name] with [template]. */
  public fun function(name: String, template: FunctionTemplate) {
    function(name) { template }
  }

  /** [function] with a template created per class (e.g. a lambda capturing values). */
  public fun function(name: String, template: IrClassContext.() -> FunctionTemplate) {
    requireMember<MemberShape.Function>(name, "function")
    functions[name] = template
  }

  private inline fun <reified M : MemberShape> requireMember(name: String, kind: String) {
    require(shape.membersNamed(name).any { it is M }) { "Shape '${shape.name}' declares no $kind '$name'" }
  }

  internal fun build() = GeneratedBodies(constructorBody, properties.toMap(), functions.toMap())
}

internal class GeneratedBodies(
  val constructor: (IrClassContext.() -> FunctionTemplate?)?,
  val properties: Map<String, IrClassContext.() -> FunctionTemplate>,
  val functions: Map<String, IrClassContext.() -> FunctionTemplate>,
)

/** Where a shape is applied for each selected class. */
internal sealed interface ClassTarget {
  data class Nested(val name: Name) : ClassTarget
  object Companion : ClassTarget

  class TopLevel(val packageFqName: FqName, private val name: (ClassInfo) -> String) : ClassTarget {
    fun classId(owner: ClassInfo): ClassId = ClassId(packageFqName, Name.identifier(name(owner)))
  }
}

internal class ClassSpec(
  val target: ClassTarget,
  val shape: ClassShape,
  val key: GeneratedDeclarationKey,
  private val typeArguments: MemberContext.() -> List<ConeKotlinType>,
  bodies: GeneratedClassBuilder.() -> Unit,
) {
  val bodies = GeneratedClassBuilder(shape).apply(bodies).build()

  fun bind(context: MemberContext): BoundShape = shape.bind(context.typeArguments())
}
