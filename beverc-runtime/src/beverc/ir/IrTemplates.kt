package beverc.ir

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.materializeBody
import beverc.model.FunctionTemplate
import beverc.model.TType
import beverc.model.TVisibility
import beverc.model.TemplateInstance
import beverc.plugin.BevercRuntimeErrors
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.patchDeclarationParents

/** Thrown when a template cannot be materialized in the target compilation. */
public class BevercTemplateException(message: String) : IllegalStateException(message)

/**
 * IR side of template materialization: fills the body (and default argument values) of a function whose
 * signature was previously generated from the same template in FIR.
 */
public object IrTemplates {
  /** Fills the body of [function], whose signature was generated in FIR from the same template. */
  public fun generateBody(function: IrSimpleFunction, instance: TemplateInstance, context: IrPluginContext) {
    MaterializeContext(context, function, instance).materializeBody()
  }

  /**
   * Replaces the body of an existing (user-written) [function] with the template's body. The template's
   * parameters (for a lambda: aligned from the end) are bound to the function's parameters and type-checked.
   */
  public fun replaceBody(function: IrSimpleFunction, instance: TemplateInstance, context: IrPluginContext) {
    generateBody(function, instance, context)
    // Implementing an `external` function: it now has a Kotlin body.
    function.isExternal = false
  }

  /**
   * Replaces the body of [function] with [template] (its splices bound, e.g. values captured by a template
   * lambda). If the template does not fit, reports `TEMPLATE_NOT_APPLICABLE` on the function, or on its class
   * when the function has no source (generated in IR), and returns `false` instead of throwing.
   */
  public fun replaceBody(function: IrSimpleFunction, template: FunctionTemplate, context: IrPluginContext): Boolean =
    reportingFailures(function, context) {
      replaceBody(
        function,
        template.instantiate(function.name.asString()),
        context
      )
    }

  /**
   * Fills [constructor]: `super()` (the superclass's constructor without arguments), the instance initializers, then
   * the statements of [template], if any. In the template, a leading `self: This` parameter is the class's `this`.
   */
  public fun constructorBody(constructor: IrConstructor, template: FunctionTemplate?, context: IrPluginContext) {
    val bodyTemplate = template ?: EMPTY_TEMPLATE
    MaterializeContext(
      context = context,
      target = constructor,
      instance = bodyTemplate.instantiate("<init>")
    ).materializeBody()
  }

  private val EMPTY_TEMPLATE = FunctionTemplate(
    name = "constructor",
    visibility = TVisibility.PUBLIC,
    isOperator = false,
    isInfix = false,
    typeParameters = emptyList(),
    receiverType = null,
    parameters = emptyList(),
    returnType = TType.Class("kotlin/Unit", emptyList(), false),
    body = null,
    isLambda = true,
  )

  /**
   * Sets the body of [function] to [statements] built with [IrQuotes] in that function's scope (so they may declare
   * locals the later ones use), and fixes the parents of declarations in them.
   */
  public fun setBody(function: IrFunction, statements: List<IrStatement>, context: IrPluginContext) {
    function.body = context
      .irFactory
      .createBlockBody(
        SYNTHETIC_OFFSET,
        SYNTHETIC_OFFSET,
        statements
      )

    function.patchDeclarationParents(function.parent)
  }

  /** [generateBody] that reports failures like [replaceBody]. */
  public fun generateBody(function: IrSimpleFunction, template: FunctionTemplate, context: IrPluginContext): Boolean =
    reportingFailures(function, context) {
      generateBody(
        function,
        template.instantiate(function.name.asString()),
        context
      )
    }

  internal fun reportingFailures(function: IrSimpleFunction, context: IrPluginContext, action: () -> Unit): Boolean {
    try {
      action()
      return true
    } catch (e: BevercTemplateException) {
      val ownSource = function.startOffset >= 0 && function.fileOrNull != null
      val element: IrDeclaration = if (ownSource) {
        function
      } else {
        (function.parent as? IrClass)
          ?: throw e
      }
      val file = element.fileOrNull
        ?: throw e

      context
        .diagnosticReporter
        .at(element, file)
        .report(BevercRuntimeErrors.TEMPLATE_NOT_APPLICABLE, e.message ?: "template is not applicable")

      return false
    }
  }
}
