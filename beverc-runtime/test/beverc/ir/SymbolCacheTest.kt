package beverc.ir

import beverc.model.TAccessor
import beverc.model.TCallee
import org.jetbrains.kotlin.ir.declarations.impl.IrExternalPackageFragmentImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrClassSymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrExternalPackageFragmentSymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrSimpleFunctionSymbolImpl
import org.jetbrains.kotlin.name.FqName
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.fail

class SymbolCacheTest {
  private val scope = IrExternalPackageFragmentImpl(IrExternalPackageFragmentSymbolImpl(), FqName("sample"))
  private val cache = SymbolCache.of(scope)

  @Test
  fun `class IDs and names have separate entries`() {
    val id = "sample/Box"
    val symbol = IrClassSymbolImpl()
    assertNull(cache.getClass(id))
    assertSame(symbol, cache.getOrPutClass(id) { symbol })
    assertSame(symbol, cache.getClass(id))
    assertSame(symbol, cache.getOrPutClass(id) { fail("Already resolved") })
    assertNull(cache.getNamedClass(id))

    val replacement = IrClassSymbolImpl()
    cache.setClass(id, replacement)
    assertSame(replacement, cache.getClass(id))
  }

  @Test
  fun `a missing class name is cached until explicitly replaced`() {
    val name = "sample.Missing"
    assertNull(cache.getOrPutNamedClass(name) { null })
    assertNull(cache.getOrPutNamedClass(name) { fail("Already checked") })

    val symbol = IrClassSymbolImpl()
    cache.setNamedClass(name, symbol)
    assertSame(symbol, cache.getNamedClass(name))
    assertSame(symbol, cache.getOrPutNamedClass(name) { fail("Already resolved") })
  }

  @Test
  fun `callables are cached by signature and a failed resolution can be retried`() {
    val callee = TCallee.Callable("sample", "Box", "add", TAccessor.FUNCTION, "Int")
    assertFailsWith<IllegalStateException> {
      cache.getOrPutCallable(callee) { error("Unavailable") }
    }

    val symbol = IrSimpleFunctionSymbolImpl()
    assertSame(symbol, cache.getOrPutCallable(callee) { symbol })
    assertSame(symbol, cache.getOrPutCallable(callee.copy()) { fail("Already resolved") })

    val overload = callee.copy(signature = "String")
    assertNull(cache.getCallable(overload))
    val other = IrSimpleFunctionSymbolImpl()
    cache.setCallable(overload, other)
    assertSame(other, cache.getCallable(overload))
    assertSame(symbol, cache.getCallable(callee))
  }
}
