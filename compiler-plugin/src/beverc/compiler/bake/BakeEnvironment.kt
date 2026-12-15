package beverc.compiler.bake

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * What the baker uses in the whole module: the model classes and the library functions as the plugin module sees them,
 * and the functions it generates for each file. A [ModelBaker] has one.
 */
internal class BakeEnvironment(context: IrPluginContext) {
  private val finder = context.finderForBuiltins()
  private val factory = context.irFactory
  val builtIns = context.irBuiltIns

  val listOf by lazy {
    collectionsFunction("listOf") {
      it.parameters.size == 1 && it.parameters[0].varargElementType != null
    }
  }

  val emptyList by lazy {
    collectionsFunction("emptyList") {
      it.parameters.isEmpty()
    }
  }

  /** `Array<Any?>`, the type of a builder's `symbols`. */
  val symbolsType by lazy { builtIns.arrayClass.typeWith(builtIns.anyNType) }

  /** `Array.get`, which reads an element of `symbols`. */
  val arrayGet by lazy { builtIns.arrayClass.owner.functions.single { it.name.asString() == "get" }.symbol }

  private val classes = HashMap<Class<*>, IrClass>()

  /** Functions to add to each file once it is no longer being transformed. */
  private val pending = LinkedHashMap<IrFile, MutableList<IrSimpleFunction>>()

  /** The class of [javaClass] (a model class) as the plugin module sees it. */
  fun irClass(javaClass: Class<*>): IrClass {
    return classes.getOrPut(javaClass) {
      val names = generateSequence(javaClass) { it.declaringClass }.map { it.simpleName }.toList().asReversed()
      val classId = ClassId(
        packageFqName = FqName(javaClass.packageName),
        relativeClassName = FqName.fromSegments(names),
        isLocal = false
      )

      finder
        .findClass(classId)
        ?.owner
        ?: error("beverc-runtime is not on the classpath: cannot find ${classId.asFqNameString()}")
    }
  }

  /** `arrayOf<Any?>(elements)`. */
  fun arrayOf(elements: List<IrExpression>): IrExpression {
    val o = SYNTHETIC_OFFSET
    return IrCallImpl(o, o, symbolsType, builtIns.arrayOf, typeArgumentsCount = 1).apply {
      typeArguments[0] = builtIns.anyNType
      arguments[0] = IrVarargImpl(o, o, symbolsType, builtIns.anyNType, elements)
    }
  }

  /**
   * A private function of [file]: [body] gives its statements and the value it returns. With [symbolsParameter], it
   * takes the builder's `symbols` array, which [body] gets. The function is added to [file] by [addGeneratedFunctions].
   */
  fun function(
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

  fun call(function: IrSimpleFunctionSymbol, type: IrType, startOffset: Int, endOffset: Int): IrCall =
    IrCallImpl(startOffset, endOffset, type, function, typeArgumentsCount = 0)

  /** Adds the functions generated for [file]. Call after transforming it: its declarations cannot change before. */
  fun addGeneratedFunctions(file: IrFile) {
    pending.remove(file)?.let { file.declarations += it }
  }

  fun mismatch(message: String): Nothing =
    error("beverc-runtime on the classpath does not match the beverc compiler plugin: $message")

  private fun collectionsFunction(name: String, predicate: (IrSimpleFunction) -> Boolean): IrSimpleFunctionSymbol {
    val functionId = CallableId(
      packageName = FqName("kotlin.collections"),
      callableName = Name.identifier(name)
    )

    return finder
      .findFunctions(functionId)
      .singleOrNull { predicate(it.owner) } ?: error("beverc: cannot find kotlin.collections.$name")
  }

  private companion object {
    val ORIGIN = IrDeclarationOrigin.GeneratedByPlugin(ModelBaker.Key)
  }
}
