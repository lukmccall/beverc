package beverc.compiler.intrinsics

import beverc.compiler.BevercErrors
import beverc.compiler.BevercNames
import beverc.compiler.read.TemplateReader
import beverc.compiler.read.readOrReport
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName

/** `template(::f)`, `template("f")` and `template { a: Int -> ... }`: the model of a template. */
internal data object TemplateIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction): Boolean {
    return callee.name.asString() == "template" && callee.kotlinFqName == BevercNames.TEMPLATE_INTRINSIC
  }

  override fun lower(call: IrCall, callee: IrSimpleFunction, context: IntrinsicContext): IrExpression {
    val argument = call.arguments.getOrNull(0)
    if (argument != null && argument.type.isString()) {
      return byName(call, argument, context)
    }
    if (argument is IrFunctionExpression) {
      return fromLambda(call, argument, context)
    }

    val target = when (argument) {
      is IrFunctionReference -> argument.symbol.owner
      is IrRichFunctionReference -> argument.reflectionTargetSymbol?.owner
      else -> null
    } as? IrSimpleFunction

    if (target == null || !target.hasAnnotation(BevercNames.TEMPLATE_ANNOTATION)) {
      context
        .at(call)
        .report(BevercErrors.NOT_A_TEMPLATE_REFERENCE)

      return call
    }

    return template(call, target, context)
  }

  override fun checkReference(reference: IrExpression, target: IrSimpleFunction, context: IntrinsicContext) {
    context
      .at(reference)
      .report(BevercErrors.INTRINSIC_REFERENCE, BevercNames.TEMPLATE_INTRINSIC.asString())
  }

  /** `template("name")`: resolves among the module's templates, preferring the caller's package. */
  private fun byName(call: IrCall, argument: IrExpression, context: IntrinsicContext): IrExpression {
    val name = (argument as? IrConst)?.value as? String
    if (name == null) {
      context
        .at(call)
        .report(BevercErrors.TEMPLATE_NOT_FOUND, "<non-constant>")

      return call
    }

    val templates = context.models.templates.keys
    val byFqName = templates.filter { it.kotlinFqName.asString() == name }
    val candidates = byFqName.ifEmpty {
      val sameName = templates.filter { it.name.asString() == name }
      sameName.filter { it.parent.kotlinFqName == context.file.packageFqName }.ifEmpty { sameName }
    }

    return when (candidates.size) {
      1 -> template(call, candidates.single(), context)

      0 -> call.also {
        context
          .at(call)
          .report(BevercErrors.TEMPLATE_NOT_FOUND, name)
      }

      else -> call.also {
        context
          .at(call)
          .report(BevercErrors.AMBIGUOUS_TEMPLATE_NAME, name)
      }
    }
  }

  /** `template { a: Int -> ... }`: reads the lambda itself; the values it captures are bound at runtime. */
  private fun fromLambda(call: IrCall, lambda: IrFunctionExpression, context: IntrinsicContext): IrExpression {
    val reader = TemplateReader(lambda.function, isLambda = true)
    val template = context
      .plugin
      .readOrReport(context.file) { reader.read() }
      ?: return call

    val start = call.startOffset
    val end = call.endOffset
    val builtIns = context.plugin.irBuiltIns
    val anyArray = builtIns.arrayClass.typeWith(builtIns.anyNType)

    val capturedArray = IrCallImpl(
      startOffset = start,
      endOffset = end,
      type = anyArray,
      symbol = builtIns.arrayOf,
      typeArgumentsCount = 1
    ).apply {
      typeArguments[0] = builtIns.anyNType
      arguments[0] = IrVarargImpl(
        start,
        endOffset = end,
        type = anyArray,
        varargElementType = builtIns.anyNType,
        elements = reader.capturedValues.map {
          IrGetValueImpl(
            startOffset = start,
            endOffset = end,
            symbol = it
          )
        },
      )
    }

    // The captured values first: the model is built right before the call, which tools reading the bytecode rely on.
    return IrCallImpl(
      startOffset = start,
      endOffset = end,
      type = call.type,
      symbol = context.bindLambdaTemplate,
      typeArgumentsCount = 0
    ).apply {
      arguments[0] = capturedArray
      arguments[1] = context.bake(template, call)
    }
  }

  /** The model of the `@Template` function [target] of this module. */
  private fun template(call: IrCall, target: IrSimpleFunction, context: IntrinsicContext): IrExpression {
    if (target !in context.models.templates) {
      context
        .at(call)
        .report(BevercErrors.TEMPLATE_FROM_OTHER_MODULE, target.kotlinFqName.asString())

      return call
    }

    val template = context.models.templates[target]
      ?: return call // already reported

    return context.bake(template, call)
  }
}
