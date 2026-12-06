package beverc.compiler.runners

import beverc.compiler.handlers.CapturedModelsDumpHandler
import beverc.compiler.services.configurePlugin
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenTestBase
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

/**
 * Compiles test data (template declarations) with the beverc plugin and runs `box()`.
 * `*.generated.txt` shows what the plugin generated: the models `template(...)` and `shape(...)` were replaced with.
 */
open class AbstractJvmBoxTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree) {
  override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
    return EnvironmentBasedStandardLibrariesPathProvider
  }

  override fun configure(builder: TestConfigurationBuilder) = with(builder) {
    super.configure(this)
    defaultDirectives {
      +JvmEnvironmentConfigurationDirectives.FULL_JDK
      +CodegenTestDirectives.IGNORE_DEXING // Avoids loading R8 from the classpath.
    }
    configureIrHandlersStep { useHandlers(::CapturedModelsDumpHandler) }
    configurePlugin()
  }
}
