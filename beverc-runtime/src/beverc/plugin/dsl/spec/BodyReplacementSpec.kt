package beverc.plugin.dsl.spec

import beverc.model.FunctionTemplate
import beverc.plugin.dsl.context.BodyContext

internal class BodyReplacementSpec(
  val template: BodyContext.() -> FunctionTemplate?,
)
