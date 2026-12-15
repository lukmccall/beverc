package beverc.compiler.bake

import beverc.compiler.BevercNames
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
    pending
      .remove(file)
      ?.let { file.declarations += it }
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
      startOffset = o
      endOffset = o
      origin = ORIGIN
      this.name = Name.identifier("$name\$cache")
      this.type = type.makeNullable()
      visibility = DescriptorVisibilities.PRIVATE
      isStatic = true
    }
    cache.parent = file

    val function = factory.buildFun {
      startOffset = o
      endOffset = o
      origin = ORIGIN
      this.name = Name.identifier(name)
      visibility = DescriptorVisibilities.PRIVATE
      returnType = type
    }
    function.parent = file


    fun getCache() = IrGetFieldImpl(
      startOffset = o,
      endOffset = o,
      symbol = cache.symbol,
      type = cache.type
    )

    val isEmpty = IrCallImpl(
      startOffset = o,
      endOffset = o,
      type = builtIns.booleanType,
      symbol = builtIns.eqeqSymbol,
      typeArgumentsCount = 0
    ).apply {
      arguments[0] = getCache()
      arguments[1] = IrConstImpl.constNull(
        startOffset = o,
        endOffset = o,
        type = cache.type
      )
    }

    val fill = IrSetFieldImpl(
      startOffset = o,
      endOffset = o,
      symbol = cache.symbol,
      receiver = null,
      value = decode(model, type),
      type = builtIns.unitType
    )

    val decodeOnce = IrWhenImpl(
      startOffset = o,
      endOffset = o,
      type = builtIns.unitType,
      origin = IrStatementOrigin.IF
    ).apply {
      branches += IrBranchImpl(
        startOffset = o,
        endOffset = o,
        condition = isEmpty,
        result = fill
      )
    }

    val result = IrTypeOperatorCallImpl(
      startOffset = o,
      endOffset = o,
      type = type,
      operator = IrTypeOperator.CAST,
      typeOperand = type,
      argument = getCache()
    )

    val body = IrReturnImpl(
      startOffset = o,
      endOffset = o,
      type = builtIns.nothingType,
      returnTargetSymbol = function.symbol,
      value = result
    )

    function.body = factory.createBlockBody(
      startOffset = o,
      endOffset = o,
      statements = listOf(decodeOnce, body)
    )

    pending.getOrPut(file) { mutableListOf() } += listOf(cache, function)
    return function
  }

  /** `decodeModel(<chunks>) as <type>`: the encoded [model], as string constants. */
  private fun decode(model: ModelNode, type: IrType): IrExpression {
    val parameter = decodeModel.owner.parameters.single()
    val chunks = encodeModel(model)
      .map {
        IrConstImpl.string(
          startOffset = o,
          endOffset = o,
          type = builtIns.stringType,
          value = it
        )
      }

    val call = IrCallImpl(
      startOffset = o,
      endOffset = o,
      type = decodeModel.owner.returnType,
      symbol = decodeModel,
      typeArgumentsCount = 0
    ).apply {
      arguments[0] = IrVarargImpl(
        startOffset = o,
        endOffset = o,
        type = parameter.type,
        varargElementType = parameter.varargElementType!!,
        elements = chunks
      )
    }

    return IrTypeOperatorCallImpl(
      startOffset = o,
      endOffset = o,
      type = type,
      operator = IrTypeOperator.CAST,
      typeOperand = type,
      argument = call
    )
  }

  /** The class of [javaClass] (a model class) as the plugin module sees it. */
  private fun modelClass(javaClass: Class<*>): IrClass {
    val names = generateSequence(javaClass) { it.declaringClass }
      .map { it.simpleName }
      .toList()
      .asReversed()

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

    private const val o = SYNTHETIC_OFFSET
  }
}
