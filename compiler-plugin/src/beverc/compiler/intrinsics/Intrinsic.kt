package beverc.compiler.intrinsics

import beverc.compiler.BevercErrors
import beverc.compiler.BevercNames
import beverc.compiler.mirrorTarget
import beverc.compiler.read.TemplateReader
import beverc.compiler.read.readOrReport
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass

/** A function of `beverc-runtime` whose calls the plugin rewrites in the plugin module. */
internal sealed interface Intrinsic {
  fun isCalledBy(callee: IrSimpleFunction): Boolean

  /** The code in place of [call] of [callee]; [call] itself when it is left alone (e.g. after an error). */
  fun IntrinsicLowering.lower(call: IrCall, callee: IrSimpleFunction): IrExpression

  /** Checks a callable reference to [target]; most intrinsics allow them. */
  fun IntrinsicLowering.checkReference(reference: IrExpression, target: IrSimpleFunction) {}

  companion object {
    val ALL: List<Intrinsic> = listOf(ShapeIntrinsic, SupertypesIntrinsic, TemplateIntrinsic)
  }
}

/** `shape(X::class)`: the model of the `@Shape` class X of this module. */
private data object ShapeIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction) =
    callee.name.asString() == "shape" && callee.kotlinFqName == BevercNames.SHAPE_INTRINSIC

  override fun IntrinsicLowering.lower(call: IrCall, callee: IrSimpleFunction): IrExpression {
    val shapeClass = (call.arguments.getOrNull(0) as? IrClassReference)?.symbol as? IrClassSymbol
    if (shapeClass == null || !shapeClass.owner.hasAnnotation(BevercNames.SHAPE_ANNOTATION)) {
      at(call).report(BevercErrors.NOT_A_SHAPE_REFERENCE)
      return call
    }
    if (shapeClass !in models.shapes) {
      at(call).report(BevercErrors.TEMPLATE_FROM_OTHER_MODULE, shapeClass.owner.kotlinFqName.asString())
      return call
    }
    val shape = models.shapes[shapeClass] ?: return call // already reported
    return bake(shape, call)
  }
}

/**
 * `supertypes(X::class)` with `@Mirror("pkg.Foo") interface X`: rewritten to `supertypes("pkg.Foo")`. Calls of the
 * other overloads are left alone. A reference to the `KClass` overload cannot be rewritten, so it is an error.
 */
private data object SupertypesIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction) =
    callee.name.asString() == "supertypes" && callee.kotlinFqName == BevercNames.SUPERTYPES_FUNCTION

  override fun IntrinsicLowering.lower(call: IrCall, callee: IrSimpleFunction): IrExpression {
    val argument = mirrorParameterIndex(callee) ?: return call
    val mirror = (call.arguments.getOrNull(argument) as? IrClassReference)?.symbol as? IrClassSymbol
    val name = mirror?.owner?.mirrorTarget()?.takeIf { it.isNotBlank() }
    if (name == null) {
      at(call).report(BevercErrors.NOT_A_MIRROR_REFERENCE)
      return call
    }
    val byName = callee.parentAsClass.functions.singleOrNull { function ->
      isCalledBy(function) && function.parameters.getOrNull(argument)?.type?.isString() == true
    } ?: error("beverc-runtime does not match this plugin: no ${BevercNames.SUPERTYPES_FUNCTION}(String, ...)")
    val start = call.startOffset
    val end = call.endOffset
    return IrCallImpl(start, end, call.type, byName.symbol, typeArgumentsCount = 0).apply {
      for (index in call.arguments.indices) {
        arguments[index] =
          if (index == argument) IrConstImpl.string(start, end, plugin.irBuiltIns.stringType, name)
          else call.arguments[index]
      }
    }
  }

  override fun IntrinsicLowering.checkReference(reference: IrExpression, target: IrSimpleFunction) {
    if (mirrorParameterIndex(target) != null) at(reference).report(BevercErrors.NOT_A_MIRROR_REFERENCE)
  }

  /** The index of the `KClass` parameter of `supertypes(mirror: KClass<*>, ...)`; `null` for the other overloads. */
  private fun IntrinsicLowering.mirrorParameterIndex(function: IrSimpleFunction): Int? =
    function.parameters.indexOfFirst { it.type.classOrNull == plugin.irBuiltIns.kClassClass }.takeIf { it >= 0 }
}

/** `template(::f)`, `template("f")` and `template { a: Int -> ... }`: the model of a template. */
private data object TemplateIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction) =
    callee.name.asString() == "template" && callee.kotlinFqName == BevercNames.TEMPLATE_INTRINSIC

  override fun IntrinsicLowering.lower(call: IrCall, callee: IrSimpleFunction): IrExpression {
    val argument = call.arguments.getOrNull(0)
    if (argument != null && argument.type.isString()) return byName(call, argument)
    if (argument is IrFunctionExpression) return fromLambda(call, argument)
    val target = when (argument) {
      is IrFunctionReference -> argument.symbol.owner
      is IrRichFunctionReference -> argument.reflectionTargetSymbol?.owner
      else -> null
    } as? IrSimpleFunction
    if (target == null || !target.hasAnnotation(BevercNames.TEMPLATE_ANNOTATION)) {
      at(call).report(BevercErrors.NOT_A_TEMPLATE_REFERENCE)
      return call
    }
    return template(call, target)
  }

  /** `template("name")`: resolves among the module's templates, preferring the caller's package. */
  private fun IntrinsicLowering.byName(call: IrCall, argument: IrExpression): IrExpression {
    val name = (argument as? IrConst)?.value as? String
    if (name == null) {
      at(call).report(BevercErrors.TEMPLATE_NOT_FOUND, "<non-constant>")
      return call
    }
    val templates = models.templates.keys
    val byFqName = templates.filter { it.kotlinFqName.asString() == name }
    val candidates = byFqName.ifEmpty {
      val sameName = templates.filter { it.name.asString() == name }
      sameName.filter { it.parent.kotlinFqName == file.packageFqName }.ifEmpty { sameName }
    }
    return when (candidates.size) {
      1 -> template(call, candidates.single())
      0 -> call.also { at(call).report(BevercErrors.TEMPLATE_NOT_FOUND, name) }
      else -> call.also { at(call).report(BevercErrors.AMBIGUOUS_TEMPLATE_NAME, name) }
    }
  }

  /** `template { a: Int -> ... }`: reads the lambda itself; the values it captures are bound at runtime. */
  private fun IntrinsicLowering.fromLambda(call: IrCall, lambda: IrFunctionExpression): IrExpression {
    val reader = TemplateReader(lambda.function, isLambda = true)
    val template = plugin.readOrReport(file) { reader.read() } ?: return call
    val start = call.startOffset
    val end = call.endOffset
    val builtIns = plugin.irBuiltIns
    val anyArray = builtIns.arrayClass.typeWith(builtIns.anyNType)
    val capturedArray = IrCallImpl(start, end, anyArray, builtIns.arrayOf, typeArgumentsCount = 1).apply {
      typeArguments[0] = builtIns.anyNType
      arguments[0] = IrVarargImpl(
        start, end, anyArray, builtIns.anyNType, reader.capturedValues.map { IrGetValueImpl(start, end, it) },
      )
    }
    // The captured values first: the model is built right before the call, which tools reading the bytecode rely on.
    return IrCallImpl(start, end, call.type, context.bindLambdaTemplate, typeArgumentsCount = 0).apply {
      arguments[0] = capturedArray
      arguments[1] = bake(template, call)
    }
  }

  /** The model of the `@Template` function [target] of this module. */
  private fun IntrinsicLowering.template(call: IrCall, target: IrSimpleFunction): IrExpression {
    if (target !in models.templates) {
      at(call).report(BevercErrors.TEMPLATE_FROM_OTHER_MODULE, target.kotlinFqName.asString())
      return call
    }
    val template = models.templates[target] ?: return call // already reported
    return bake(template, call)
  }
}
