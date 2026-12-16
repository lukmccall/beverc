package beverc.ir

import org.jetbrains.kotlin.builtins.DefaultBuiltIns
import org.jetbrains.kotlin.descriptors.impl.ModuleDescriptorImpl
import org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment
import org.jetbrains.kotlin.ir.declarations.impl.IrExternalPackageFragmentImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrModuleFragmentImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrExternalPackageFragmentSymbolImpl
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.storage.LockBasedStorageManager

/**
 * A package fragment outside of any source file.
 *
 * From Kotlin 2.5.0 an external package fragment has to belong to a module, so it gets an empty one of its own.
 */
internal fun externalPackageFragment(fqName: FqName): IrExternalPackageFragment {
  val descriptor = ModuleDescriptorImpl(
    moduleName = Name.special("<external>"),
    storageManager = LockBasedStorageManager("external"),
    builtIns = DefaultBuiltIns.Instance
  )
  return IrExternalPackageFragmentImpl(
    IrExternalPackageFragmentSymbolImpl(),
    fqName,
    IrModuleFragmentImpl(descriptor)
  )
}
