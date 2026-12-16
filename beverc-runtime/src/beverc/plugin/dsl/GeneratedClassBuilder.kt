package beverc.plugin.dsl

import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.MemberShape
import beverc.plugin.dsl.context.IrClassContext
import beverc.plugin.dsl.context.MemberContext
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType

/**
 * Supplies IR bodies for members declared by a shape. [MembersBuilder.nestedClass],
 * [MembersBuilder.companion] and [MembersBuilder.topLevelClass] share this builder.
 */
@BevercDsl
public class GeneratedClassBuilder internal constructor(
  internal val shape: ClassShape,
  internal val key: GeneratedDeclarationKey,
  internal val typeArguments: MemberContext.() -> List<ConeKotlinType>,
) {
  internal var constructorBody: (IrClassContext.() -> FunctionTemplate?)? = null
    private set
  internal val propertyInitializers = mutableMapOf<String, IrClassContext.() -> FunctionTemplate>()
  internal val functionBodies = mutableMapOf<String, IrClassContext.() -> FunctionTemplate>()

  /** Runs [template] after `super()` and the instance initializers in each generated constructor. */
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
    propertyInitializers[name] = template
  }

  /** Fills the body of the shape's function [name] with [template]. */
  public fun function(name: String, template: FunctionTemplate) {
    function(name) { template }
  }

  /** [function] with a template created per class (e.g. a lambda capturing values). */
  public fun function(name: String, template: IrClassContext.() -> FunctionTemplate) {
    requireMember<MemberShape.Function>(name, "function")
    functionBodies[name] = template
  }

  private inline fun <reified M : MemberShape> requireMember(name: String, kind: String) {
    require(shape.membersNamed(name).any { it is M }) { "Shape '${shape.name}' declares no $kind '$name'" }
  }
}
