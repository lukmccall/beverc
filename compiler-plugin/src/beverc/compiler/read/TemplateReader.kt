package beverc.compiler.read

import beverc.compiler.BevercNames
import beverc.compiler.read.element.Captures
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.type.TypeContext
import beverc.model.FunctionTemplate
import beverc.model.TParameter
import beverc.model.TReturnTarget
import beverc.model.TType
import beverc.model.TValueRef
import beverc.model.TValueSymbol
import beverc.model.TVisibility
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.hasAnnotation

/**
 * Reads a fully resolved `@Template` function, or a template lambda, (signature + body IR) into a [FunctionTemplate].
 *
 * Every reference to a declaration becomes a symbolic one (class id / callable id + signature), so the model can be
 * materialized in another compilation by `beverc.ir.IrTemplates`.
 *
 * The reader reads the signature. The body is read in a root [ReadContext] that the reader seeds with all it needs:
 * the [TypeContext], the receiver, the parameters, the return target and (for a lambda) the [Captures]. Each statement
 * and expression is read by an [ElementReader] ([ElementReader.ALL] lists them all).
 */
internal class TemplateReader(
  private val function: IrSimpleFunction,
  private val isLambda: Boolean = false
) {
  private val types = TypeContext(typeParameters = function.typeParameters, "the template")
  private val receiverParameter = function.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
  private val regularParameters = function.parameters.filter { it.kind == IrParameterKind.Regular }

  /** Values captured by a template lambda, and the splice parameters they became. */
  private val captures = if (isLambda) {
    Captures(regularParameters.map { it.name.asString() })
  } else {
    null
  }

  val capturedValues: List<IrValueSymbol>
    get() = captures?.values.orEmpty()

  fun read(): FunctionTemplate {
    validateDeclaration()

    val context = ReadContext.root(types, captures)

    receiverParameter?.let { context.declare(it.symbol, TValueRef.Receiver) }
    context.declareReturnTarget(function.symbol, TReturnTarget.Template)

    val symbols = regularParameters
      .map { context.declare(it.symbol) }

    val declared = regularParameters
      .zip(symbols)
      .map { (p, symbol) -> parameter(p, symbol, context) }

    val body = when (val body = function.body) {
      is IrBlockBody ->
        TExpr.Block(
          statements = body.statements.map(context::statement),
          type = UNIT,
          origin = null,
          isComposite = false
        )

      is IrExpressionBody -> TExpr.Block(
        statements = listOf(
          TExpr.Return(
            target = TReturnTarget.Template,
            value = context.expr(body.expression)
          )
        ),
        type = UNIT,
        origin = null,
        isComposite = false,
      )

      else -> fail(function, "template '${function.name}' must have a body")
    }

    // The captures are known once the body is read.
    val parameters = declared + captures?.parameters.orEmpty()

    return if (isLambda) {
      FunctionTemplate(
        name = "lambda",
        visibility = TVisibility.PUBLIC,
        isOperator = false,
        isInfix = false,
        typeParameters = emptyList(),
        receiverType = null,
        parameters = parameters,
        returnType = types.type(function.returnType, function),
        body = body,
        isLambda = true,
      )
    } else {
      FunctionTemplate(
        name = function.name.asString(),
        visibility = visibility(function.visibility),
        isOperator = function.isOperator,
        isInfix = function.isInfix,
        typeParameters = function.typeParameters.map(types::typeParameter),
        receiverType = receiverParameter?.let { types.type(it.type, it) },
        parameters = parameters,
        returnType = types.type(function.returnType, function),
        body = body,
      )
    }
  }

  private fun validateDeclaration() {
    if (isLambda) {
      if (function.parameters.any { it.kind != IrParameterKind.Regular }) {
        fail(function, "template lambdas with receivers")
      }
      return
    }

    if (function.parent !is IrFile) {
      fail(function, "templates must be top-level functions")
    }

    if (function.isSuspend) {
      fail(function, "suspend templates")
    }

    if (function.isInline) {
      fail(function, "inline templates")
    }

    if (function.isExpect) {
      fail(function, "expect templates")
    }

    if (function.parameters.any { it.kind == IrParameterKind.Context }) {
      fail(function, "context parameters")
    }
  }

  private fun parameter(p: IrValueParameter, symbol: TValueSymbol, context: ReadContext): TParameter {
    val isSplice = p.hasAnnotation(BevercNames.SPLICE_ANNOTATION)
    val type = types.type(p.type, p)
    if (isSplice) {
      val classId = (type as? TType.Class)?.classId
      if (classId !in BevercNames.SPLICEABLE_TYPES || p.varargElementType != null) {
        fail(p, "splice parameter '${p.name}' must have a primitive, String or beverc handle type")
      }

      if (p.defaultValue != null){
        fail(p, "splice parameter '${p.name}' cannot have a default value")
      }
    }

    return TParameter(
      symbol = symbol,
      type = type,
      isSplice = isSplice,
      varargElementType = p.varargElementType?.let { types.type(it, p) },
      isCrossinline = p.isCrossinline,
      isNoinline = p.isNoinline,
      defaultValue = p.defaultValue?.expression?.let(context::expr),
    )
  }

  companion object {
    private val UNIT = TType.Class("kotlin/Unit", emptyList(), isNullable = false)
  }
}
