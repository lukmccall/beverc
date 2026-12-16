package beverc.plugin.dsl.spec

import beverc.model.TemplateInstance
import beverc.plugin.dsl.context.MemberContext

internal class MemberFunctionSpec(
  val name: String,
  val isOverride: Boolean,
  val instance: MemberContext.() -> TemplateInstance,
)
