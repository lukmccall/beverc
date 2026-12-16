package beverc.example.runners

import beverc.compiler.services.RegistrarConfigurator
import beverc.example.ExamplePluginRegistrar
import beverc.example.handlers.GeneratedFirDumpHandler
import beverc.example.handlers.GeneratedKotlinLikeDumpHandler
import beverc.example.services.ExampleTestDirectives
import beverc.example.services.StringHolderConfigurator
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureFirHandlersStep
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.runners.AbstractFirPhasedDiagnosticTest
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenTestBase
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

/**
 * Compiles *user code* with the example plugin (which was itself built from templates) and runs `box()`.
 * Only what the plugin generated is dumped: its FIR into `*.generated.fir.txt`, its IR as Kotlin-like source into
 * `*.generated.kt.txt`.
 */
open class AbstractExampleBoxTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree) {
  override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider =
    EnvironmentBasedStandardLibrariesPathProvider

  override fun configure(builder: TestConfigurationBuilder) = with(builder) {
    super.configure(this)
    useDirectives(ExampleTestDirectives)
    defaultDirectives {
      +JvmEnvironmentConfigurationDirectives.FULL_JDK
      +CodegenTestDirectives.IGNORE_DEXING
    }
    configureFirHandlersStep { useHandlers(::GeneratedFirDumpHandler) }
    configureIrHandlersStep { useHandlers(::GeneratedKotlinLikeDumpHandler) }
    useConfigurators({ RegistrarConfigurator(it, ExamplePluginRegistrar()) })
  }
}

/** Diagnostic tests; the FIR the plugin generated is dumped into `*.generated.fir.txt`. */
open class AbstractExampleDiagnosticTest : AbstractFirPhasedDiagnosticTest(FirParser.LightTree) {
  override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider =
    EnvironmentBasedStandardLibrariesPathProvider

  override fun configure(builder: TestConfigurationBuilder) = with(builder) {
    super.configure(builder)
    useDirectives(ExampleTestDirectives)
    defaultDirectives {
      +FirDiagnosticsDirectives.DISABLE_GENERATED_FIR_TAGS
      +JvmEnvironmentConfigurationDirectives.FULL_JDK
      +CodegenTestDirectives.IGNORE_DEXING
    }
    configureFirHandlersStep { useHandlers(::GeneratedFirDumpHandler) }
    useConfigurators(::StringHolderConfigurator, { RegistrarConfigurator(it, ExamplePluginRegistrar()) })
  }
}
