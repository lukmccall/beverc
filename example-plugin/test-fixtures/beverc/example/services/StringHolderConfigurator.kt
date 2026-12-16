package beverc.example.services

import beverc.plugin.bevercPlugin
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.EnvironmentConfigurator
import org.jetbrains.kotlin.test.services.TestServices

/** Adds Holder<String> before the example plugin requests Holder<Owner> for @Labeled classes. */
internal class StringHolderConfigurator(testServices: TestServices) : EnvironmentConfigurator(testServices) {
  override fun CompilerPluginRegistrar.ExtensionStorage.registerCompilerExtensions(
    module: TestModule,
    configuration: CompilerConfiguration,
  ) {
    bevercPlugin {
      classesAnnotatedWith("test.StringHolder") {
        supertypes("beverc.example.Holder") { listOf(session.builtinTypes.stringType.coneType) }
      }
    }.registerExtensions(this)
  }
}
