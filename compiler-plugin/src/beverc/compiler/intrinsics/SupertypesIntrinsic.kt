package beverc.compiler.intrinsics

import beverc.compiler.BevercErrors
import beverc.compiler.BevercNames
import beverc.compiler.mirrorTarget
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass

/**
 * `supertypes(X::class)` with `@Mirror("pkg.Foo") interface X`: rewritten to `supertypes("pkg.Foo")`. Calls of the
 * other overloads are left alone. A reference to the `KClass` overload cannot be rewritten, so it is an error.
 */
internal data object SupertypesIntrinsic : Intrinsic {
  override fun isCalledBy(callee: IrSimpleFunction): Boolean {
    return callee.name.asString() == "supertypes" && callee.kotlinFqName == BevercNames.SUPERTYPES_FUNCTION
  }

  override fun lower(call: IrCall, callee: IrSimpleFunction, context: IntrinsicContext): IrExpression {
    val argument = mirrorParameterIndex(callee, context)
      ?: return call

    val mirror = (call.arguments.getOrNull(argument)
      as? IrClassReference)?.symbol
      as? IrClassSymbol

    val name = mirror
      ?.owner
      ?.mirrorTarget()
      ?.takeIf { it.isNotBlank() }
    if (name == null) {
      context
        .at(call)
        .report(BevercErrors.NOT_A_MIRROR_REFERENCE)

      return call
    }

    val byName = callee
      .parentAsClass
      .functions
      .singleOrNull { function ->
        isCalledBy(function) && function.parameters.getOrNull(argument)?.type?.isString() == true
      }
      ?: error("beverc-runtime does not match this plugin: no ${BevercNames.SUPERTYPES_FUNCTION}(String, ...)")

    val start = call.startOffset
    val end = call.endOffset
    return IrCallImpl(
      startOffset = start,
      endOffset = end,
      type = call.type,
      symbol = byName.symbol,
      typeArgumentsCount = 0
    ).apply {
      for (index in call.arguments.indices) {
        arguments[index] =
          if (index == argument) {
            IrConstImpl.string(
              startOffset = start,
              endOffset = end,
              type = context.plugin.irBuiltIns.stringType,
              value = name
            )
          } else {
            call.arguments[index]
          }
      }
    }
  }

  override fun checkReference(reference: IrExpression, target: IrSimpleFunction, context: IntrinsicContext) {
    if (mirrorParameterIndex(target, context) != null) {
      context
        .at(reference)
        .report(BevercErrors.NOT_A_MIRROR_REFERENCE)
    }
  }

  /** The index of the `KClass` parameter of `supertypes(mirror: KClass<*>, ...)`; `null` for the other overloads. */
  private fun mirrorParameterIndex(function: IrSimpleFunction, context: IntrinsicContext): Int? {
    return function.parameters
      .indexOfFirst { it.type.classOrNull == context.plugin.irBuiltIns.kClassClass }
      .takeIf { it >= 0 }
  }
}
