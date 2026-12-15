package beverc.compiler.read

import beverc.compiler.BevercErrors
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile

/** Code a model cannot express, reported as a compilation error at [element]. */
internal class ReadException(val element: IrElement, message: String) : Exception(message)

internal fun fail(element: IrElement, message: String): Nothing = throw ReadException(element, message)

/** Runs [read]; when the code cannot be read into a model, reports why and returns `null`. */
internal fun <T : Any> IrPluginContext.readOrReport(file: IrFile, read: () -> T): T? = try {
  read()
} catch (e: ReadException) {
  diagnosticReporter
    .at(e.element, file)
    .report(BevercErrors.UNSUPPORTED_IN_TEMPLATE, e.message ?: "unknown construct")
  null
}
