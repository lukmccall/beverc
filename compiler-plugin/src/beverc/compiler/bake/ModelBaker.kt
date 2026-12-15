package beverc.compiler.bake

import beverc.compiler.bake.value.IrContext
import beverc.compiler.bake.write.ValueWriter
import beverc.model.ModelNode
import beverc.model.ModelSymbol
import beverc.model.ModelWriter
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.name.Name
import java.util.*

/**
 * Bakes a captured model (a `FunctionTemplate` or a `ClassShape`) into the plugin module: `template(...)` and
 * `shape(...)` become calls of a private function of their file, `beverc$model$<n>()`, which constructs the model.
 *
 * Baking has two steps:
 * 1. A [ValueWriter] is the [ModelWriter] of the model: each node writes its constructor arguments ([ModelNode.write])
 *    and becomes a [beverc.compiler.bake.value.Value], a call of the primary constructor of its class, as the plugin
 *    module sees it in `beverc-runtime`. Each kind of field has its [beverc.compiler.bake.write.FieldWriter]. A node
 *    that does not fit its class (another `beverc-runtime` version) fails here, at compile time.
 * 2. Each value turns into IR ([beverc.compiler.bake.value.Value.toIr]) in an [IrContext].
 *
 * A [ModelSymbol] is shared by its declaration and its uses, so it is constructed once: the builder first puts the
 * model's symbols into an array, `symbols`, and each use reads its element.
 *
 * Large models are split: a subtree is moved into a helper function `beverc$model$<n>$<m>(symbols)` when a function
 * would otherwise construct more than [MAX_NODES_PER_FUNCTION] values, far below the JVM's 64 KB limit of bytecode per
 * method.
 */
internal class ModelBaker(context: IrPluginContext) {
  private val environment = BakeEnvironment(context)

  /** The function baking each model in each file: a model used twice in a file is built by one function. */
  private val builders = HashMap<IrFile, IdentityHashMap<ModelNode, IrSimpleFunction>>()

  fun buildersFileMap(file: IrFile): IdentityHashMap<ModelNode, IrSimpleFunction> {
    return builders.getOrPut(file) {
      IdentityHashMap()
    }
  }

  /** A call of the function that constructs [model] in [file] (generated on first use). */
  fun bake(file: IrFile, model: ModelNode, startOffset: Int, endOffset: Int): IrCall {
    val fileMap = buildersFileMap(file)
    val builder = fileMap.getOrPut(model) {
      val name = "$BUILDER_PREFIX${builders.getValue(file).size}"
      val writer = ValueWriter(environment)
      val value = model.write(writer)
      val symbols = writer.symbols
      // Creating the symbols costs the builder their values and the instructions storing them into the array.
      value.split(limit = MAX_NODES_PER_FUNCTION - symbols.sumOf { it.cost + 1 })
      environment.function(
        file = file,
        name = name,
        returnType = value.type,
        symbolsParameter = false
      ) { function, _ ->
        // Symbols never refer to symbols, so they are built without the array.
        val withoutSymbols = IrContext(environment, file, name, symbols = null)
        if (symbols.isEmpty()) {
          return@function emptyList<IrStatement>() to value.toIr(withoutSymbols)
        }

        val array = buildVariable(
          parent = function,
          startOffset = SYNTHETIC_OFFSET,
          endOffset = SYNTHETIC_OFFSET,
          origin = IrDeclarationOrigin.DEFINED,
          name = Name.identifier("symbols"),
          type = environment.symbolsType,
        ).apply {
          initializer = environment.arrayOf(symbols.map { it.toIr(withoutSymbols) })
        }
        listOf(array) to value.toIr(IrContext(environment, file, name, symbols = array))
      }
    }

    return environment.call(
      function = builder.symbol,
      type = builder.returnType,
      startOffset = startOffset,
      endOffset = endOffset
    )
  }

  /** Adds the functions generated for [file]. Call after transforming it: its declarations cannot change before. */
  fun addGeneratedFunctions(file: IrFile) {
    environment.addGeneratedFunctions(file)
  }

  internal object Key : GeneratedDeclarationKey() {
    override fun toString(): String = "BevercModel"
  }

  companion object {
    /** Name prefix of the functions building a model: `beverc$model$0`, and their helpers `beverc$model$0$0`, ... */
    const val BUILDER_PREFIX = "beverc\$model\$"

    /** Values one function constructs at most; each costs about 10 bytes of bytecode. */
    const val MAX_NODES_PER_FUNCTION = 2000
  }
}
