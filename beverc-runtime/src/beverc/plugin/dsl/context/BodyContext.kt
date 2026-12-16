package beverc.plugin.dsl.context

import beverc.plugin.firSymbol
import beverc.plugin.isGeneratedWith
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.findClassInfo
import beverc.plugin.selection.toClassInfo
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName

/** Information about a function whose body is being replaced (IR phase). */
public class BodyContext internal constructor(
  public val function: IrSimpleFunction,
  public val pluginContext: IrPluginContext,
) {
  private val owner: IrClass?
    get() = function.parent as? IrClass

  public val functionName: String
    get() = function.name.asString()

  public val className: String?
    get() = owner?.name?.asString()

  public val fqName: String
    get() = function.kotlinFqName.asString()

  /** The class declaring the function, if it is a member. */
  public val classInfo: ClassInfo? by lazy {
    owner?.toClassInfo()
  }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? {
    return pluginContext.findClassInfo(fqName)
  }

  /**
   * The member a `sibling(...)` rule generated for [function] (with [key], if given), or `null`. Pass it to a
   * template as `functionRef(...)` to call exactly that function.
   */
  public fun generatedSibling(key: GeneratedDeclarationKey? = null): IrSimpleFunction? {
    val original = function.firSymbol
      ?: return null

    return owner?.functions?.firstOrNull { sibling ->
      sibling.origin is IrDeclarationOrigin.GeneratedByPlugin &&
        (key == null || sibling.isGeneratedWith(key)) && sibling.siblingOrigin?.original == original
    }
  }

  /** The original function if [function] is a generated sibling. */
  public val generatedFrom: IrSimpleFunction? by lazy {
    val original = function.siblingOrigin?.original
      ?: return@lazy null

    owner?.functions?.firstOrNull { it.firSymbol == original }
  }
}
