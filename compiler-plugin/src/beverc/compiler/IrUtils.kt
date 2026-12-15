package beverc.compiler

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.util.getAnnotation

/** The name of the class a `@Mirror` stands for: `""` for an unnamed mirror, `null` when this is not a mirror. */
internal fun IrClass.mirrorTarget(): String? {
  val annotation = getAnnotation(BevercNames.MIRROR_ANNOTATION)
    ?: return null
  return (annotation.arguments.getOrNull(0) as? IrConst)?.value as? String ?: ""
}

/** Whether this is a top-level function of the `beverc` package, that is of `beverc-runtime`. */
internal val IrSimpleFunction.isBevercApi: Boolean
  get() {
    return when (val parent = parent) {
      is IrPackageFragment -> parent.packageFqName == BevercNames.BEVERC_PACKAGE

      // Library top-level functions may sit in a file facade class.
      is IrClass -> parent.isFileFacade &&
        (parent.parent as? IrPackageFragment)?.packageFqName == BevercNames.BEVERC_PACKAGE

      else -> false
    }
  }

/** Whether this class is the JVM class of a file's top-level declarations: transparent in names. */
internal val IrClass.isFileFacade: Boolean
  get() = origin in FILE_FACADE_ORIGINS

private val FILE_FACADE_ORIGINS = setOf(
  IrDeclarationOrigin.FILE_CLASS,
  IrDeclarationOrigin.SYNTHETIC_FILE_CLASS,
  IrDeclarationOrigin.JVM_MULTIFILE_CLASS,
)

/** Index of the extension receiver in [IrFunction.parameters], or -1. */
internal val IrFunction.extensionReceiverIndex: Int
  get() = parameters.indexOfFirst { it.kind == IrParameterKind.ExtensionReceiver }

/** Indexes of the regular parameters in [IrFunction.parameters]. */
internal val IrFunction.regularIndices: List<Int>
  get() = parameters.indices.filter { parameters[it].kind == IrParameterKind.Regular }
