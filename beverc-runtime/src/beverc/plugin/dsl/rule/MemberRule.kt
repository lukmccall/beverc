package beverc.plugin.dsl.rule

import beverc.plugin.dsl.context.IrClassContext
import beverc.plugin.dsl.spec.BodyReplacementSpec
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.dsl.spec.MemberFunctionSpec
import beverc.plugin.dsl.spec.SupertypeSpec
import beverc.plugin.selection.ClassSelector

internal class MemberRule(
  val selector: ClassSelector,
  val functions: List<MemberFunctionSpec>,
  val replacements: Map<String, List<BodyReplacementSpec>>,
  val supertypes: List<SupertypeSpec>,
  val classes: List<ClassSpec>,
  val irBlocks: List<IrClassContext.() -> Unit>,
) {
  val topLevelClasses = classes.filterIsInstance<ClassSpec.TopLevel>()
}
