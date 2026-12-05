package beverc.plugin

import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.TO_STRING
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.SourceElementPositioningStrategies
import org.jetbrains.kotlin.diagnostics.error1
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory

/** Errors reported by plugins built with beverc, in the compilation of *user* code. */
public object BevercRuntimeErrors : KtDiagnosticsContainer() {
  /** A template does not fit the function it is applied to (a redefined or generated body). */
  public val TEMPLATE_NOT_APPLICABLE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<KtElement, String>()

  /** A `supertypes(...)` rule cannot add its supertype to a selected class (unknown class, wrong type arguments...). */
  public val SUPERTYPE_NOT_APPLICABLE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String>
    by error1<KtElement, String>(SourceElementPositioningStrategies.DECLARATION_NAME)

  override fun getRendererFactory(): BaseDiagnosticRendererFactory = BevercRuntimeErrorMessages
}

internal object BevercRuntimeErrorMessages : BaseDiagnosticRendererFactory() {
  override val MAP by KtDiagnosticFactoryToRendererMap("Beverc") { map ->
    map.put(BevercRuntimeErrors.TEMPLATE_NOT_APPLICABLE, "{0}", TO_STRING)
    map.put(BevercRuntimeErrors.SUPERTYPE_NOT_APPLICABLE, "{0}", TO_STRING)
  }
}
