package beverc.plugin.dsl.context

import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.findClassInfo
import beverc.plugin.selection.toClassInfo
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.util.companionObject

/** The class selected by a rule, available in generated bodies and `ir { }` blocks. */
public class IrClassContext internal constructor(
  /** The selected class, even when generating a body inside one of its nested classes. */
  public val owner: IrClass,
  public val pluginContext: IrPluginContext,
) {
  public val className: String
    get() = owner.name.asString()

  public val classInfo: ClassInfo by lazy { owner.toClassInfo() }

  /** A nested class of [owner], generated or written by the user. */
  public fun nestedClass(name: String): IrClass? {
    return owner.declarations.asSequence().filterIsInstance<IrClass>().firstOrNull { it.name.asString() == name }
  }

  /** The companion of [owner], generated or written by the user. */
  public val companion: IrClass?
    get() = owner.companionObject()

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? {
    return pluginContext.findClassInfo(fqName)
  }
}
