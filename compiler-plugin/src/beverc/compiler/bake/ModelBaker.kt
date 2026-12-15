package beverc.compiler.bake

import beverc.compiler.BevercNames
import beverc.internal.decodeModel
import beverc.internal.encodeModel
import beverc.model.ModelNode
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildField
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrBranchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhenImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import java.util.*

/**
 * Bakes a captured model (a `FunctionTemplate` or a `ClassShape`) into the plugin module: `template(...)` and
 * `shape(...)` become calls of a private function of their file, `beverc$model$<n>()`, which decodes the model:
 *
 * ```
 * private fun beverc$model$0(): FunctionTemplate = decodeModel("<chunk>", ...) as FunctionTemplate
 * ```
 *
 * The model is encoded in the binary format of `beverc-runtime` ([encodeModel]), as string constants. A model of any
 * size is one small method, far below the JVM's 64 KB limit of bytecode per method. The builder decodes the model once
 * and keeps it in a private static field (see [builder]).
 */
internal class ModelBaker(context: IrPluginContext) {
  private val finder = context.finderForBuiltins()
  private val builtIns = context.irBuiltIns
  private val factory = context.irFactory

  /** `beverc.internal.decodeModel`: decodes the model at run time. */
  private val decodeModel: IrSimpleFunctionSymbol by lazy {
    val decodeFunctionId = CallableId(
      packageName = BevercNames.INTERNAL_PACKAGE,
      callableName = Name.identifier(BevercNames.DECODE_MODEL_NAME)
    )

    finder
      .findFunctions(decodeFunctionId)
      .singleOrNull()
      ?: error("beverc-runtime is not on the classpath: cannot find ${decodeFunctionId.asSingleFqName()}")
  }

  /** The function baking each model in each file: a model used twice in a file is built by one function. */
  private val builders = HashMap<IrFile, IdentityHashMap<ModelNode, IrSimpleFunction>>()

  /** Declarations to add to each file once it is no longer being transformed: the builders and their caches. */
  private val pending = LinkedHashMap<IrFile, MutableList<IrDeclaration>>()

  fun buildersFileMap(file: IrFile): IdentityHashMap<ModelNode, IrSimpleFunction> {
    return builders.getOrPut(file) {
      IdentityHashMap()
    }
  }

  /** A call of the function that decodes [model] in [file] (generated on first use). */
  fun bake(file: IrFile, model: ModelNode, startOffset: Int, endOffset: Int): IrCall {
    val fileMap = buildersFileMap(file)
    val builder = fileMap.getOrPut(model) {
      builder(
        file = file,
        name = "$BUILDER_PREFIX${fileMap.size}",
        model = model
      )
    }

    return IrCallImpl(
      startOffset = startOffset,
      endOffset = endOffset,
      type = builder.returnType,
      symbol = builder.symbol,
      typeArgumentsCount = 0
    )
  }

  /**
   * Adds the builders and caches generated for [file]. Call after transforming it: its declarations cannot change
   * before.
   */
  fun addGeneratedFunctions(file: IrFile) {
    pending.remove(file)?.let { file.declarations += it }
  }

  /**
   * The builder of [model] in [file]: it decodes the model on its first call, and keeps it in a private static field of
   * the file, `<name>$cache`, for the later calls.
   *
   * ```
   * private fun <name>(): <model class> {
   *   if (<name>$cache == null) <name>$cache = decodeModel(<chunks>) as <model class>
   *   return <name>$cache as <model class>
   * }
   * ```
   *
   * The field is not synchronized: two threads can both decode the model on their first call. Either result is a
   * correct model, and a model is immutable, so the race is harmless.
   */
  private fun builder(file: IrFile, name: String, model: ModelNode): IrSimpleFunction {
    val type = modelClass(model.javaClass).defaultType
    val cache = factory.buildField {
      startOffset = SYNTHETIC_OFFSET
      endOffset = SYNTHETIC_OFFSET
      origin = ORIGIN
      this.name = Name.identifier("$name\$cache")
      this.type = type.makeNullable()
      visibility = DescriptorVisibilities.PRIVATE
      isStatic = true
    }
    cache.parent = file

    val function = factory.buildFun {
      startOffset = SYNTHETIC_OFFSET
      endOffset = SYNTHETIC_OFFSET
      origin = ORIGIN
      this.name = Name.identifier(name)
      visibility = DescriptorVisibilities.PRIVATE
      returnType = type
    }
    function.parent = file

    val o = SYNTHETIC_OFFSET
    fun getCache() = IrGetFieldImpl(o, o, cache.symbol, cache.type)
    val isEmpty = IrCallImpl(o, o, builtIns.booleanType, builtIns.eqeqSymbol, typeArgumentsCount = 0).apply {
      arguments[0] = getCache()
      arguments[1] = IrConstImpl.constNull(o, o, cache.type)
    }
    val fill = IrSetFieldImpl(o, o, cache.symbol, null, decode(model, type), builtIns.unitType)
    val decodeOnce = IrWhenImpl(o, o, builtIns.unitType, IrStatementOrigin.IF).apply {
      branches += IrBranchImpl(o, o, isEmpty, fill)
    }
    val result = IrTypeOperatorCallImpl(o, o, type, IrTypeOperator.CAST, type, getCache())
    val body = IrReturnImpl(o, o, builtIns.nothingType, function.symbol, result)
    function.body = factory.createBlockBody(o, o, listOf(decodeOnce, body))
    pending.getOrPut(file) { mutableListOf() } += listOf(cache, function)
    return function
  }

  /** `decodeModel(<chunks>) as <type>`: the encoded [model], as string constants. */
  private fun decode(model: ModelNode, type: IrType): IrExpression {
    val o = SYNTHETIC_OFFSET
    val parameter = decodeModel.owner.parameters.single()
    val chunks = encodeModel(model).map { IrConstImpl.string(o, o, builtIns.stringType, it) }
    val call = IrCallImpl(o, o, decodeModel.owner.returnType, decodeModel, typeArgumentsCount = 0).apply {
      arguments[0] = IrVarargImpl(o, o, parameter.type, parameter.varargElementType!!, chunks)
    }
    return IrTypeOperatorCallImpl(o, o, type, IrTypeOperator.CAST, type, call)
  }

  /** The class of [javaClass] (a model class) as the plugin module sees it. */
  private fun modelClass(javaClass: Class<*>): IrClass {
    val names = generateSequence(javaClass) { it.declaringClass }.map { it.simpleName }.toList().asReversed()
    val classId = ClassId(
      packageFqName = FqName(javaClass.packageName),
      relativeClassName = FqName.fromSegments(names),
      isLocal = false
    )

    return finder
      .findClass(classId)
      ?.owner
      ?: error("beverc-runtime is not on the classpath: cannot find ${classId.asFqNameString()}")
  }

  internal object Key : GeneratedDeclarationKey() {
    override fun toString(): String = "BevercModel"
  }

  companion object {
    /** Name prefix of the functions decoding a model: `beverc$model$0`, `beverc$model$1`, ... */
    const val BUILDER_PREFIX = "beverc\$model\$"

    private val ORIGIN = IrDeclarationOrigin.GeneratedByPlugin(Key)
  }
}
