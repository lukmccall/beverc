package beverc.plugin.dsl.spec

import beverc.fir.ShapeParameter
import beverc.model.ClassShape
import beverc.plugin.dsl.context.SiblingContext
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.name.Name

/** A member generated next to every selected function, from the shape function [member]. */
internal class SiblingSpec(
  val shape: ClassShape,
  val member: String,
  val key: GeneratedDeclarationKey,
  val typeArguments: SiblingContext.() -> List<ConeKotlinType>,
  val parameters: SiblingContext.() -> List<ShapeParameter>,
  val name: SiblingContext.() -> Name,
  val body: BodyReplacementSpec?,
)
