package beverc.compiler.read

import beverc.compiler.BevercNames
import beverc.model.TVariance
import beverc.model.TVisibility
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.types.Variance

/** The model of a declaration's [visibility]. */
internal fun visibility(visibility: DescriptorVisibility): TVisibility = when (visibility) {
  DescriptorVisibilities.PRIVATE -> TVisibility.PRIVATE
  DescriptorVisibilities.INTERNAL -> TVisibility.INTERNAL
  DescriptorVisibilities.PROTECTED -> TVisibility.PROTECTED
  else -> TVisibility.PUBLIC
}

/** The model of a type parameter's or a type argument's [variance]. */
internal fun variance(variance: Variance): TVariance = when (variance) {
  Variance.INVARIANT -> TVariance.INVARIANT
  Variance.IN_VARIANCE -> TVariance.IN
  Variance.OUT_VARIANCE -> TVariance.OUT
}

/**
 * Fails when a model would refer to [declaration], used at [at], but the target compilation does not have it:
 * declarations compiled in this module (i.e. in the plugin) do not exist there, and `beverc` declarations are
 * compile-time only.
 */
internal fun checkAvailableInTarget(declaration: IrDeclaration, at: IrElement) {
  if (declaration.fileOrNull != null) {
    val name = (declaration as? IrDeclarationWithName)?.name ?: "<anonymous>"
    fail(at, "reference to '$name', which is declared in the plugin module and won't exist in the target compilation")
  }
  val fqName = (declaration as? IrDeclarationWithName)?.fqNameWhenAvailable
  if (fqName != null && fqName.startsWith(BevercNames.BEVERC_PACKAGE)) {
    fail(at, "reference to '$fqName', beverc API is not available in the target compilation")
  }
}
