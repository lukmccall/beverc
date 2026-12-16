package beverc.plugin.dsl.rule

import beverc.plugin.dsl.spec.BodyReplacementSpec
import beverc.plugin.dsl.spec.SiblingSpec
import beverc.plugin.selection.FunctionSelector

internal class FunctionRule(
  val selector: FunctionSelector,
  val replacements: List<BodyReplacementSpec>,
  val siblings: List<SiblingSpec>,
)
