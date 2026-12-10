package beverc.compiler.read.element.call

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.ir.IrSignatures
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.constructedClass

/** `Foo(a, b)`: a constructor by class and signature. */
internal data object ConstructorCallReader : ElementReader<IrConstructorCall>(IrConstructorCall::class.java) {
  override fun read(element: IrConstructorCall, context: ReadContext): TExpr {
    val constructor = element.symbol.owner
    val constructedClass = constructor.constructedClass
    checkAvailableInTarget(constructedClass, element)
    return TExpr.ConstructorCall(
      classId = context.classId(constructedClass, element),
      signature = IrSignatures.of(constructor),
      typeArguments = element.typeArguments.map {
        context.type(it ?: fail(element, "constructor call without type arguments"), element)
      },
      constructorTypeArgumentsCount = constructor.typeParameters.size,
      arguments = element.arguments.map { it?.let(context::expr) },
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
    )
  }
}
