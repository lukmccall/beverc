package beverc.plugin.dsl

import beverc.fir.ShapeParameter
import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.MemberShape
import beverc.plugin.BevercShapeKey
import beverc.plugin.selection.FunctionSelector
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.name.Name

@BevercDsl
public class FunctionsBuilder internal constructor() {
  private val replacements = mutableListOf<BodyReplacement>()
  private val siblings = mutableListOf<SiblingSpec>()

  /** Replaces the bodies of the matching functions with [template]. */
  public fun replaceBody(template: FunctionTemplate) {
    replaceBody { template }
  }

  /** Replaces bodies with a template chosen per function; return `null` to keep a function unchanged. */
  public fun replaceBody(template: BodyContext.() -> FunctionTemplate?) {
    replacements += template
  }

  /**
   * Generates a member next to every matching member function, from the function [member] of [shape]: named [name]
   * (by default the original's, i.e. an overload), with [parameters] where the shape declares
   * `vararg ...: ParameterSplice`. [body] fills it in IR (an `external` shape function needs none).
   *
   * In IR, [BodyContext.generatedSibling] finds the sibling of a function, and [BodyContext.generatedFrom] the
   * function of a sibling: exactly, not by name.
   */
  public fun sibling(
    shape: ClassShape,
    member: String,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: SiblingContext.() -> List<ConeKotlinType> = { emptyList() },
    parameters: SiblingContext.() -> List<ShapeParameter> = { emptyList() },
    name: SiblingContext.() -> Name = { original.name },
    body: (BodyContext.() -> FunctionTemplate?)? = null,
  ) {
    require(shape.membersNamed(member).count { it is MemberShape.Function } == 1) {
      "Shape '${shape.name}' declares no single function '$member'"
    }
    siblings += SiblingSpec(shape, member, key, typeArguments, parameters, name, body)
  }

  internal fun build(selector: FunctionSelector) = FunctionRule(selector, replacements.toList(), siblings.toList())
}

internal typealias BodyReplacement = BodyContext.() -> FunctionTemplate?

internal class FunctionRule(
  val selector: FunctionSelector,
  val replacements: List<BodyReplacement>,
  val siblings: List<SiblingSpec>,
)

/** A member generated next to every selected function, from the shape function [member]. */
internal class SiblingSpec(
  val shape: ClassShape,
  val member: String,
  val key: GeneratedDeclarationKey,
  val typeArguments: SiblingContext.() -> List<ConeKotlinType>,
  val parameters: SiblingContext.() -> List<ShapeParameter>,
  val name: SiblingContext.() -> Name,
  val body: (BodyContext.() -> FunctionTemplate?)?,
)
