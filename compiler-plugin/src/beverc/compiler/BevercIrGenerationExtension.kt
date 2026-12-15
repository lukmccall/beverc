package beverc.compiler

import beverc.compiler.bake.ModelBaker
import beverc.compiler.intrinsics.IntrinsicContext
import beverc.compiler.intrinsics.IntrinsicLowering
import beverc.compiler.read.CapturedModels
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * Turns the templates and shapes of the plugin module into code that constructs their models:
 *
 * 1. **read** (`beverc.compiler.read`): the IR of every `@Template` function and `@Shape` class (the input AST)
 *    becomes a model (the domain AST, see `beverc.model.ModelNode`); code a model cannot express is reported;
 * 2. **bake** (`beverc.compiler.bake`): a model becomes a generated function of the plugin module that constructs it;
 * 3. **intrinsics** (`beverc.compiler.intrinsics`): `template(...)`, `shape(...)` and `supertypes(...)` calls are
 *    rewritten, the first two into calls of the baked functions.
 */
class BevercIrGenerationExtension : IrGenerationExtension {
  override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
    val models = CapturedModels.read(moduleFragment, pluginContext)
    val baker = ModelBaker(pluginContext)

    for (file in moduleFragment.files) {
      val context = IntrinsicContext(
        plugin = pluginContext,
        models = models,
        baker = baker,
        file = file
      )
      file.transformChildrenVoid(IntrinsicLowering(context))
      baker.addGeneratedFunctions(file)
    }
  }
}
