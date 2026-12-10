package beverc.compiler.bake

import beverc.model.ModelNode
import beverc.model.ModelSymbol
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.util.functions
import beverc.model.ModelWriter
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isBoolean
import org.jetbrains.kotlin.ir.types.isInt
import org.jetbrains.kotlin.ir.types.isNullable
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubclassOf
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import java.util.IdentityHashMap

/**
 * Bakes a captured model (a `FunctionTemplate` or a `ClassShape`) into the plugin module: `template(...)` and
 * `shape(...)` become calls of a private function of their file, `beverc$model$<n>()`, which constructs the model.
 *
 * The baker is a [ModelWriter]: each node writes its constructor arguments ([ModelNode.write]) and becomes a call of
 * the primary constructor of its class, as the plugin module sees it in `beverc-runtime`. Objects become object
 * accesses, enums enum entries, lists `listOf(...)` calls. A node that does not fit its class (another `beverc-runtime`
 * version) fails here, at compile time.
 *
 * A [ModelSymbol] is shared by its declaration and its uses, so it is constructed once: the builder first puts the
 * model's symbols into an array, `symbols`, and each use reads its element.
 *
 * Large models are split: a subtree is moved into a helper function `beverc$model$<n>$<m>(symbols)` when a function
 * would otherwise construct more than [MAX_NODES_PER_FUNCTION] values, far below the JVM's 64 KB limit of bytecode per
 * method.
 */
internal class ModelBaker(private val context: IrPluginContext) {
  private val finder = context.finderForBuiltins()
  private val builtIns = context.irBuiltIns
  private val factory = context.irFactory

  private val listOf by lazy {
    collectionsFunction("listOf") { it.parameters.size == 1 && it.parameters[0].varargElementType != null }
  }
  private val emptyList by lazy { collectionsFunction("emptyList") { it.parameters.isEmpty() } }

  private val classes = HashMap<Class<*>, IrClass>()

  /** The function baking each model in each file: a model used twice in a file is built by one function. */
  private val builders = HashMap<IrFile, IdentityHashMap<ModelNode, IrSimpleFunction>>()

  /** Functions to add to each file once it is no longer being transformed. */
  private val pending = LinkedHashMap<IrFile, MutableList<IrSimpleFunction>>()

  /** A call of the function that constructs [model] in [file] (generated on first use). */
  fun bake(file: IrFile, model: ModelNode, startOffset: Int, endOffset: Int): IrCall {
    val builder = builders.getOrPut(file) { IdentityHashMap() }.getOrPut(model) {
      val name = "$BUILDER_PREFIX${builders.getValue(file).size}"
      val writer = ValueWriter()
      val value = model.write(writer)
      val symbols = writer.symbols
      // Creating the symbols costs the builder their values and the instructions storing them into the array.
      split(value, limit = MAX_NODES_PER_FUNCTION - symbols.sumOf { it.cost + 1 })
      val emitter = Emitter(file, name, takesSymbols = symbols.isNotEmpty())
      function(file, name, value.type, symbolsParameter = false) { function, _ ->
        if (symbols.isEmpty()) return@function emptyList<IrStatement>() to emitter.emit(value, null)
        val array = buildVariable(
          function, SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, IrDeclarationOrigin.DEFINED, Name.identifier("symbols"),
          symbolsType,
        ).apply { initializer = arrayOf(symbols.map { emitter.emit(it, null) }) }
        listOf(array) to emitter.emit(value, array)
      }
    }
    return call(builder.symbol, builder.returnType, startOffset, endOffset)
  }

  /** Adds the functions generated for [file]. Call after transforming it: its declarations cannot change before. */
  fun addGeneratedFunctions(file: IrFile) {
    pending.remove(file)?.let { file.declarations += it }
  }

  // ---------------------------------------------------------------------------------------------- the value tree

  /** A model value and its [cost], the number of values its expression constructs (a split value costs one call). */
  private sealed class Value(val type: IrType) {
    var cost: Int = 1
  }

  private class Leaf(type: IrType, val build: (start: Int, end: Int) -> IrExpression) : Value(type)

  private class Construct(type: IrType, val constructor: IrConstructorSymbol, val arguments: MutableList<Value>) :
    Value(type)

  private class ListOf(type: IrType, val elementType: IrType, val elements: MutableList<Value>) : Value(type)

  /** [value], built by a helper function of its own. */
  private class Split(val value: Value) : Value(value.type)

  /** The symbol at [index] of the builder's `symbols` array. */
  private class SymbolRef(type: IrType, val index: Int) : Value(type)

  /**
   * Turns each node into a call of its class's primary constructor, with the fields it writes as arguments. A
   * [ModelSymbol] becomes a [SymbolRef]; its constructor call goes into [symbols], once.
   */
  private inner class ValueWriter : ModelWriter<Value> {
    private val indexes = IdentityHashMap<ModelSymbol, Int>()
    val symbols = mutableListOf<Value>()

    override fun node(node: ModelNode, tag: String, vararg fields: Any?): Value {
      if (node !is ModelSymbol) return construct(node, fields)
      val index = indexes.getOrPut(node) { symbols.size.also { symbols += construct(node, fields) } }
      return SymbolRef(symbols[index].type, index)
    }

    private fun construct(node: ModelNode, fields: Array<out Any?>): Value {
      val irClass = irClass(node.javaClass)
      val type = irClass.defaultType
      if (irClass.kind == ClassKind.OBJECT) {
        if (fields.isNotEmpty()) mismatch("${irClass.name} is an object, but its node writes fields")
        return Leaf(type) { s, e -> IrGetObjectValueImpl(s, e, type, irClass.symbol) }
      }
      val constructor = irClass.primaryConstructor ?: mismatch("${irClass.name} has no primary constructor")
      val parameters = constructor.parameters
      if (parameters.size != fields.size) {
        mismatch("the constructor of ${irClass.name} has ${parameters.size} parameters, its node writes ${fields.size}")
      }
      val arguments = parameters.zip(fields).mapTo(ArrayList()) { (parameter, field) ->
        field(field, parameter.type) { "${irClass.name}(${parameter.name})" }
      }
      return Construct(type, constructor.symbol, arguments).apply { cost = 1 + arguments.sumOf { it.cost } }
    }

    private fun field(value: Any?, expected: IrType, where: () -> String): Value {
      fun check(fits: Boolean) {
        if (!fits) mismatch("${where()} cannot take ${value?.javaClass?.name ?: "null"}")
      }
      return when (value) {
        null -> Leaf(expected) { s, e -> IrConstImpl.constNull(s, e, expected) }.also { check(expected.isNullable()) }
        is String -> Leaf(builtIns.stringType) { s, e -> IrConstImpl.string(s, e, builtIns.stringType, value) }
          .also { check(expected.isString() || expected.isNullableString()) }
        is Int -> Leaf(builtIns.intType) { s, e -> IrConstImpl.int(s, e, builtIns.intType, value) }
          .also { check(expected.isInt()) }
        is Boolean -> Leaf(builtIns.booleanType) { s, e -> IrConstImpl.boolean(s, e, builtIns.booleanType, value) }
          .also { check(expected.isBoolean()) }
        is Enum<*> -> enumEntry(value).also { check(fits(it.type, expected)) }
        is ModelNode -> value.write(this).also { check(fits(it.type, expected)) }
        is List<*> -> {
          check(expected.classOrNull == builtIns.listClass)
          val elementType = (expected as IrSimpleType).arguments.single().typeOrNull ?: builtIns.anyNType
          val elements = value.mapTo(ArrayList()) { field(it, elementType, where) }
          // Each element also costs the instructions storing it into the vararg array.
          ListOf(builtIns.listClass.typeWith(elementType), elementType, elements)
            .apply { cost = 1 + elements.sumOf { it.cost + 1 } }
        }
        else -> mismatch("${where()}: ${value.javaClass.name} is not a model field")
      }
    }

    private fun fits(actual: IrType, expected: IrType): Boolean {
      val actualClass = actual.classOrNull?.owner ?: return false
      val expectedClass = expected.classOrNull?.owner ?: return false
      return actualClass.isSubclassOf(expectedClass)
    }

    private fun IrType.isNullableString(): Boolean = isNullable() && classOrNull == builtIns.stringClass
  }

  private fun enumEntry(value: Enum<*>): Value {
    val irClass = irClass(value.declaringJavaClass)
    val entry = irClass.declarations.filterIsInstance<IrEnumEntry>().singleOrNull { it.name.asString() == value.name }
      ?: mismatch("enum entry ${irClass.name}.${value.name} not found")
    return Leaf(irClass.defaultType) { s, e -> IrGetEnumValueImpl(s, e, irClass.defaultType, entry.symbol) }
  }

  /**
   * Moves the largest subtrees of [value] (bottom up) into helper functions until each function constructs at most
   * [MAX_NODES_PER_FUNCTION] values. Updates the [Value.cost]s.
   */
  private fun split(value: Value, limit: Int = MAX_NODES_PER_FUNCTION) {
    val children = when (value) {
      is Construct -> value.arguments
      is ListOf -> value.elements
      is Leaf, is Split, is SymbolRef -> return
    }
    children.forEach { split(it) }
    val overhead = if (value is ListOf) children.size + 1 else 1
    var cost = overhead + children.sumOf { it.cost }
    while (cost > limit) {
      val largest = children.indices.filter { children[it].cost > 1 }.maxByOrNull { children[it].cost } ?: break
      cost -= children[largest].cost - 1
      children[largest] = Split(children[largest])
    }
    value.cost = cost
  }

  // ---------------------------------------------------------------------------------------------- the IR

  /**
   * Emits the values of one builder function and its helpers, named `<builder>$0`, `<builder>$1`, ... When the model
   * has symbols, each function reads them from `symbols`: a local of the builder, a parameter of a helper.
   */
  private inner class Emitter(
    private val file: IrFile,
    private val builderName: String,
    private val takesSymbols: Boolean,
  ) {
    private var helpers = 0

    fun emit(value: Value, symbols: IrValueDeclaration?): IrExpression {
      val o = SYNTHETIC_OFFSET
      return when (value) {
        is Leaf -> value.build(o, o)
        is Construct -> IrConstructorCallImpl(
          o, o, value.type, value.constructor, typeArgumentsCount = 0, constructorTypeArgumentsCount = 0,
        ).apply {
          value.arguments.forEachIndexed { i, argument -> arguments[i] = emit(argument, symbols) }
        }
        is ListOf -> if (value.elements.isEmpty()) {
          IrCallImpl(o, o, value.type, emptyList, typeArgumentsCount = 1).apply { typeArguments[0] = value.elementType }
        } else {
          IrCallImpl(o, o, value.type, listOf, typeArgumentsCount = 1).apply {
            typeArguments[0] = value.elementType
            arguments[0] = IrVarargImpl(
              o, o, builtIns.arrayClass.typeWith(value.elementType), value.elementType,
              value.elements.map { emit(it, symbols) },
            )
          }
        }
        is Split -> {
          val helper = function(file, "$builderName$${helpers++}", value.type, takesSymbols) { _, parameter ->
            emptyList<IrStatement>() to emit(value.value, parameter)
          }
          call(helper.symbol, helper.returnType, o, o).apply {
            if (symbols != null) arguments[0] = IrGetValueImpl(o, o, symbols.type, symbols.symbol)
          }
        }
        is SymbolRef -> {
          val array = symbols ?: error("a symbol outside of a builder")
          val element = IrCallImpl(o, o, builtIns.anyNType, arrayGet, typeArgumentsCount = 0).apply {
            arguments[0] = IrGetValueImpl(o, o, array.type, array.symbol)
            arguments[1] = IrConstImpl.int(o, o, builtIns.intType, value.index)
          }
          IrTypeOperatorCallImpl(o, o, value.type, IrTypeOperator.CAST, value.type, element)
        }
      }
    }
  }

  private val symbolsType by lazy { builtIns.arrayClass.typeWith(builtIns.anyNType) }

  private val arrayGet by lazy { builtIns.arrayClass.owner.functions.single { it.name.asString() == "get" }.symbol }

  /** `arrayOf<Any?>(elements)`. */
  private fun arrayOf(elements: List<IrExpression>): IrExpression {
    val o = SYNTHETIC_OFFSET
    return IrCallImpl(o, o, symbolsType, builtIns.arrayOf, typeArgumentsCount = 1).apply {
      typeArguments[0] = builtIns.anyNType
      arguments[0] = IrVarargImpl(o, o, symbolsType, builtIns.anyNType, elements)
    }
  }

  /**
   * A private function of [file]: [body] gives its statements and the value it returns. With [symbolsParameter], it
   * takes the builder's `symbols` array, which [body] gets.
   */
  private fun function(
    file: IrFile,
    name: String,
    returnType: IrType,
    symbolsParameter: Boolean,
    body: (IrSimpleFunction, IrValueParameter?) -> Pair<List<IrStatement>, IrExpression>,
  ): IrSimpleFunction {
    val function = factory.buildFun {
      startOffset = SYNTHETIC_OFFSET
      endOffset = SYNTHETIC_OFFSET
      origin = ORIGIN
      this.name = Name.identifier(name)
      visibility = DescriptorVisibilities.PRIVATE
      this.returnType = returnType
    }
    function.parent = file
    val parameter = if (symbolsParameter) function.addValueParameter("symbols", symbolsType) else null
    pending.getOrPut(file) { mutableListOf() } += function
    val o = SYNTHETIC_OFFSET
    val (statements, value) = body(function, parameter)
    val result = IrReturnImpl(o, o, builtIns.nothingType, function.symbol, value)
    function.body = factory.createBlockBody(o, o, statements + result)
    return function
  }

  private fun call(function: IrSimpleFunctionSymbol, type: IrType, startOffset: Int, endOffset: Int): IrCall =
    IrCallImpl(startOffset, endOffset, type, function, typeArgumentsCount = 0)

  /** The class of [javaClass] (a model class) as the plugin module sees it. */
  private fun irClass(javaClass: Class<*>): IrClass = classes.getOrPut(javaClass) {
    val names = generateSequence(javaClass) { it.declaringClass }.map { it.simpleName }.toList().asReversed()
    val classId = ClassId(FqName(javaClass.packageName), FqName.fromSegments(names), isLocal = false)
    finder.findClass(classId)?.owner
      ?: error("beverc-runtime is not on the classpath: cannot find ${classId.asFqNameString()}")
  }

  private fun collectionsFunction(name: String, predicate: (IrSimpleFunction) -> Boolean): IrSimpleFunctionSymbol =
    finder.findFunctions(CallableId(FqName("kotlin.collections"), Name.identifier(name)))
      .singleOrNull { predicate(it.owner) } ?: error("beverc: cannot find kotlin.collections.$name")

  private fun mismatch(message: String): Nothing =
    error("beverc-runtime on the classpath does not match the beverc compiler plugin: $message")

  internal object Key : GeneratedDeclarationKey() {
    override fun toString(): String = "BevercModel"
  }

  companion object {
    /** Name prefix of the functions building a model: `beverc$model$0`, and their helpers `beverc$model$0$0`, ... */
    const val BUILDER_PREFIX = "beverc\$model\$"

    /** Values one function constructs at most; each costs about 10 bytes of bytecode. */
    const val MAX_NODES_PER_FUNCTION = 2000

    private val ORIGIN = IrDeclarationOrigin.GeneratedByPlugin(Key)
  }
}
