package beverc.ir

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.materializeBody
import beverc.ir.materialize.materializeExpression
import beverc.ir.materialize.materializeStatements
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
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.util.fileOrNull

/** Thrown when a template cannot be materialized in the target compilation. */
public class BevercTemplateException(message: String) : IllegalStateException(message)

/** Builds Kotlin IR expressions, statements and complete function bodies from Beverc templates. */
public object IrTemplates {
  /**
   * Builds an expression in [scope]. A multi-statement template becomes a block ending in its result.
   * If the result is a member access, [origin] can override its statement origin.
   * Throws [BevercTemplateException] if the template cannot be applied.
   */
  public fun expression(
    template: FunctionTemplate,
    scope: IrDeclarationParent,
    context: IrPluginContext,
    origin: IrStatementOrigin? = null,
  ): IrExpression {
    val expression = fragmentContext(template, scope, context).materializeExpression()
    if (origin != null && expression is IrMemberAccessExpression<*>) {
      expression.origin = origin
    }
    return expression
  }

  /**
   * Builds statements to insert into [scope]. Template parameters bind to the enclosing function's
   * parameters. A trailing return yields its value without returning from that function.
   * Throws [BevercTemplateException] if the template cannot be applied.
   */
  public fun statements(
    template: FunctionTemplate,
    scope: IrDeclarationParent,
    context: IrPluginContext,
  ): List<IrStatement> {
    return fragmentContext(template, scope, context).materializeStatements()
  }

  private fun fragmentContext(
    template: FunctionTemplate,
    scope: IrDeclarationParent,
    context: IrPluginContext,
  ): MaterializeContext {
    val name = (scope as? IrFunction)?.name?.asString() ?: "expression"
    return MaterializeContext(context, scope, template.instantiate(name))
  }

  /** Fills the body of [function], whose signature was generated in FIR from the same template. */
  public fun generateBody(function: IrSimpleFunction, instance: TemplateInstance, context: IrPluginContext) {
    MaterializeContext(context, function, instance).materializeBody()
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

      // A body that failed stays empty, so it can be attempted again: report each failure once. (From Kotlin 2.4 the
      // test framework shows repeated diagnostics once; before, as many times as they were reported.)
      val message = e.message ?: "template is not applicable"
      val reported = element.reportedTemplateFailures
        ?: HashSet<String>().also { element.reportedTemplateFailures = it }
      if (reported.add(message)) {
        context
          .diagnosticReporter
          .at(element, file)
          .report(BevercRuntimeErrors.TEMPLATE_NOT_APPLICABLE, message)
      }

      return false
    }
  }

  /** The `TEMPLATE_NOT_APPLICABLE` messages already reported on a declaration. */
  private var IrDeclaration.reportedTemplateFailures: MutableSet<String>? by irAttribute(copyByDefault = false)
}
