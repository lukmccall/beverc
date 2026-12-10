package beverc.compiler.read

import beverc.compiler.BevercNames
import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * The models of the `@Template` functions and `@Shape` classes of one module. A value is `null` when the declaration
 * could not be read (the error is already reported).
 */
internal class CapturedModels private constructor() {
  val templates = LinkedHashMap<IrSimpleFunction, FunctionTemplate?>()
  val shapes = HashMap<IrClassSymbol, ClassShape?>()

  companion object {
    /** Reads every template and shape of [module], reporting code a model cannot express. */
    fun read(module: IrModuleFragment, context: IrPluginContext): CapturedModels {
      val models = CapturedModels()
      for (file in module.files) {
        file.acceptChildrenVoid(object : IrVisitorVoid() {
          override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

          override fun visitClass(declaration: IrClass) {
            if (declaration.hasAnnotation(BevercNames.SHAPE_ANNOTATION)) {
              models.shapes[declaration.symbol] = context.readOrReport(file) { ShapeReader(declaration).read() }
            }
            super.visitClass(declaration)
          }

          override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            if (declaration.hasAnnotation(BevercNames.TEMPLATE_ANNOTATION)) {
              models.templates[declaration] = context.readOrReport(file) { TemplateReader(declaration).read() }
            }
            super.visitSimpleFunction(declaration)
          }
        })
      }
      return models
    }
  }
}
