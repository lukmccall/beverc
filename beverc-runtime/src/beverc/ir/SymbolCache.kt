package beverc.ir

import beverc.model.TCallee
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.fileOrNull

/**
 * All templates in a module share resolved symbols. The module owns the cache for the lifetime
 * of the compilation. Resolvers run only on a cache miss.
 */
internal class SymbolCache private constructor() {
  private val classes = HashMap<String, IrClassSymbol>()
  private val namedClasses = HashMap<String, IrClassSymbol?>()
  private val callables = HashMap<TCallee, IrSimpleFunctionSymbol>()

  /** Class IDs use the `ClassId.asString()` format. */
  fun getClass(classId: String): IrClassSymbol? = classes[classId]

  fun setClass(classId: String, symbol: IrClassSymbol) {
    classes[classId] = symbol
  }

  inline fun getOrPutClass(classId: String, resolve: () -> IrClassSymbol): IrClassSymbol {
    return getClass(classId) ?: resolve().also { setClass(classId, it) }
  }

  fun getNamedClass(fqName: String): IrClassSymbol? = namedClasses[fqName]

  fun setNamedClass(fqName: String, symbol: IrClassSymbol?) {
    namedClasses[fqName] = symbol
  }

  /** A cached null means the finder already tried this name and found no class. */
  inline fun getOrPutNamedClass(fqName: String, resolve: () -> IrClassSymbol?): IrClassSymbol? {
    if (fqName in namedClasses) {
      return getNamedClass(fqName)
    }

    return resolve().also { setNamedClass(fqName, it) }
  }

  fun getCallable(callee: TCallee): IrSimpleFunctionSymbol? = callables[callee]

  fun setCallable(callee: TCallee, symbol: IrSimpleFunctionSymbol) {
    callables[callee] = symbol
  }

  inline fun getOrPutCallable(callee: TCallee, resolve: () -> IrSimpleFunctionSymbol): IrSimpleFunctionSymbol {
    return getCallable(callee) ?: resolve().also { setCallable(callee, it) }
  }

  companion object {
    private var IrModuleFragment.bevercSymbols: SymbolCache? by irAttribute(copyByDefault = false)

    /** The cache of the module [scope] belongs to (a fresh one for a scope outside of any source file). */
    fun of(scope: IrDeclarationParent): SymbolCache {
      val module = ((scope as? IrFile)
        ?: (scope as? IrDeclaration)?.fileOrNull)?.module
        ?: return SymbolCache()

      return module.bevercSymbols ?: SymbolCache().also { module.bevercSymbols = it }
    }
  }
}
