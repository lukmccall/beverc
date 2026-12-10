package beverc.compiler.read.element.controlflow

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.element.value.VariableReader
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.expressions.*

/** `try { } catch (e: E) { } finally { }`. Each catch is a scope that declares its parameter. */
internal data object TryReader : ElementReader<IrTry>(IrTry::class.java) {
  override fun read(element: IrTry, context: ReadContext) = TExpr.Try(
    context.expr(element.tryResult),
    element.catches.map {
      val scope = context.nested()
      TExpr.Catch(VariableReader.read(it.catchParameter, scope), scope.expr(it.result))
    },
    element.finallyExpression?.let(context::expr),
    context.type(element.type, element),
  )
}
