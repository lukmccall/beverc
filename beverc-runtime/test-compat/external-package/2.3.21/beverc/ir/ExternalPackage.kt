package beverc.ir

import org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment
import org.jetbrains.kotlin.ir.declarations.impl.IrExternalPackageFragmentImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrExternalPackageFragmentSymbolImpl
import org.jetbrains.kotlin.name.FqName

/** A package fragment outside of any source file and module. */
internal fun externalPackageFragment(fqName: FqName): IrExternalPackageFragment {
  return IrExternalPackageFragmentImpl(IrExternalPackageFragmentSymbolImpl(), fqName)
}
