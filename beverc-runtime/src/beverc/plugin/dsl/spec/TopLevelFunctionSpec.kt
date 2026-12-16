package beverc.plugin.dsl.spec

import beverc.model.TemplateInstance
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

internal class TopLevelFunctionSpec(
  val packageFqName: FqName,
  val instance: TemplateInstance,
  val fileName: String,
) {
  val callableId = CallableId(packageFqName, Name.identifier(instance.name))
}
