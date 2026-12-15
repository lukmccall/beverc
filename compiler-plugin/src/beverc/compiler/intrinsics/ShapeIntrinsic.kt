package beverc.compiler.intrinsics

import beverc.compiler.BevercErrors
import beverc.compiler.BevercNames
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName

/** `shape(X::class)`: the model of the `@Shape` class X of this module. */
internal data object ShapeIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction): Boolean {
    return callee.name.asString() == "shape" && callee.kotlinFqName == BevercNames.SHAPE_INTRINSIC
  }

  override fun lower(call: IrCall, callee: IrSimpleFunction, context: IntrinsicContext): IrExpression {
    val shapeClass = (call.arguments.getOrNull(0) as? IrClassReference)?.symbol as? IrClassSymbol
    if (shapeClass == null || !shapeClass.owner.hasAnnotation(BevercNames.SHAPE_ANNOTATION)) {
      context
        .at(call)
        .report(BevercErrors.NOT_A_SHAPE_REFERENCE)

      return call
    }

    if (shapeClass !in context.models.shapes) {
      context
        .at(call)
        .report(
          BevercErrors.TEMPLATE_FROM_OTHER_MODULE,
          shapeClass.owner.kotlinFqName.asString()
        )

      return call
    }

    val shape = context.models.shapes[shapeClass]
      ?: return call // already reported

    return context.bake(shape, call)
  }

  override fun checkReference(reference: IrExpression, target: IrSimpleFunction, context: IntrinsicContext) {
    context
      .at(reference)
      .report(
        BevercErrors.INTRINSIC_REFERENCE,
        BevercNames.SHAPE_INTRINSIC.asString()
      )
  }
}
