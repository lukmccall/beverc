package beverc.plugin.dsl.spec

import beverc.model.ClassShape
import beverc.plugin.dsl.context.MemberContext
import org.jetbrains.kotlin.fir.types.ConeKotlinType

/** Supertypes added to every selected class: those of a shape, or an existing class named in the target compilation. */
internal sealed class SupertypeSpec(
  val typeArguments: MemberContext.() -> List<ConeKotlinType>
) {
  class Shaped(
    val shape: ClassShape,
    typeArguments: MemberContext.() -> List<ConeKotlinType>
  ) : SupertypeSpec(typeArguments)

  class Named(
    val fqName: String,
    typeArguments: MemberContext.() -> List<ConeKotlinType>
  ) : SupertypeSpec(typeArguments)
}
