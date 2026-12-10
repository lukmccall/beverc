package beverc.compiler.handlers

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.FqName

/**
 * Reads back a model the beverc plugin generated as code (see `beverc.compiler.bake.ModelBaker`): evaluates the
 * constructor calls, object and enum entry accesses, `listOf` / `emptyList` calls, the builder's `symbols` array (its
 * elements are read with `symbols[i] as T`) and the calls of the builder's helper functions. A model that does not
 * read back the same as it was captured fails the dump comparison.
 */
object GeneratedModelReader {
  /** Name prefix of the generated functions: `beverc$model$0` builds a model, `beverc$model$0$0` a part of it. */
  private const val PREFIX = "beverc\$model\$"
  private val BUILDER = Regex(Regex.escape(PREFIX) + "\\d+")

  val BIND_LAMBDA: FqName = FqName("beverc.internal.bindLambdaTemplate")

  /** Whether [function] builds a model or a part of one. */
  fun isGenerated(function: IrFunction): Boolean = function.name.asString().startsWith(PREFIX)

  /** Whether [call] calls the function building a whole model (not a part of one). */
  fun isBuilderCall(call: IrCall): Boolean = BUILDER.matches(call.symbol.owner.name.asString())

  fun read(expression: IrExpression): Any? = read(expression, emptyMap())

  /** [values]: the values of the variables and parameters in scope (the `symbols` array). */
  private fun read(expression: IrExpression, values: Map<IrValueSymbol, Any?>): Any? = when (expression) {
    is IrConst -> expression.value
    is IrGetObjectValue -> javaClass(expression.symbol.owner).getField("INSTANCE").get(null)
    is IrGetEnumValue -> {
      val entry = expression.symbol.owner
      javaClass(entry.parentAsClass).enumConstants.single { (it as Enum<*>).name == entry.name.asString() }
    }
    is IrGetValue -> {
      if (expression.symbol !in values) error("Unexpected value in a generated model: ${expression.render()}")
      values[expression.symbol]
    }
    is IrTypeOperatorCall -> {
      if (expression.operator != IrTypeOperator.CAST) error("Unexpected IR in a generated model: ${expression.render()}")
      read(expression.argument, values)
    }
    is IrConstructorCall -> {
      val arguments = expression.arguments.map { read(it ?: error("A default argument in a generated model"), values) }
      javaClass(expression.symbol.owner.parentAsClass).constructors
        .single { !it.isSynthetic && it.parameterCount == arguments.size }
        .newInstance(*arguments.toTypedArray())
    }
    is IrCall -> {
      val function = expression.symbol.owner
      when {
        isGenerated(function) -> {
          val arguments = expression.arguments.map { read(it ?: error("A default argument in a generated model"), values) }
          call(function, arguments)
        }
        function.kotlinFqName == LIST_OF || function.kotlinFqName == ARRAY_OF -> {
          val elements = (expression.arguments.single() as IrVararg).elements.map { read(it as IrExpression, values) }
          if (function.kotlinFqName == ARRAY_OF) elements.toTypedArray() else elements
        }
        function.kotlinFqName == EMPTY_LIST -> emptyList<Any?>()
        function.kotlinFqName == ARRAY_GET ->
          (read(expression.arguments[0]!!, values) as Array<*>)[read(expression.arguments[1]!!, values) as Int]
        else -> error("Unexpected call in a generated model: ${expression.render()}")
      }
    }
    else -> error("Unexpected IR in a generated model: ${expression.render()}")
  }

  /** Runs a generated [function]: its `val`s, then its `return`. */
  private fun call(function: IrFunction, arguments: List<Any?>): Any? {
    val values = HashMap<IrValueSymbol, Any?>()
    function.parameters.zip(arguments).forEach { (parameter, argument) -> values[parameter.symbol] = argument }
    for (statement in (function.body as IrBlockBody).statements) {
      when (statement) {
        is IrVariable -> values[statement.symbol] = read(statement.initializer!!, values)
        is IrReturn -> return read(statement.value, values)
        else -> error("Unexpected statement in a generated model: ${statement.render()}")
      }
    }
    error("A generated function without a return: ${function.render()}")
  }

  private fun javaClass(irClass: IrClass): Class<*> {
    val classId = irClass.classId ?: error("A local class in a generated model: ${irClass.render()}")
    val binaryName = classId.relativeClassName.asString().replace('.', '$')
    return Class.forName(classId.packageFqName.asString() + "." + binaryName)
  }

  private val LIST_OF = FqName("kotlin.collections.listOf")
  private val EMPTY_LIST = FqName("kotlin.collections.emptyList")
  private val ARRAY_OF = FqName("kotlin.arrayOf")
  private val ARRAY_GET = FqName("kotlin.Array.get")
}
