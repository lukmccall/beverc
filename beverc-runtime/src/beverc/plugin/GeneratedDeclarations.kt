package beverc.plugin

import beverc.model.TemplateInstance
import beverc.plugin.dsl.spec.SiblingSpec
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataKey
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataRegistry
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction

/** Marks declarations generated from templates; carries everything the IR phase needs to build the body. */
public class BevercTemplateKey(
  public val instance: TemplateInstance,
  public val isOverride: Boolean = false,
) : GeneratedDeclarationKey() {
  override fun toString(): String = "Beverc(${instance.name})"
}

/** The default key of declarations generated from shapes when the plugin passes none. */
public object BevercShapeKey : GeneratedDeclarationKey() {
  override fun toString(): String = "BevercShape"
}

/** Which function a sibling was generated for, and from which rule. Kept on the generated FIR declaration. */
internal class SiblingOrigin(val original: FirNamedFunctionSymbol, val spec: SiblingSpec)

private object SiblingOriginKey : FirDeclarationDataKey()

internal var FirDeclaration.siblingOrigin: SiblingOrigin? by FirDeclarationDataRegistry.data(SiblingOriginKey)

/** The FIR link of an IR function generated as a sibling, read through its FIR metadata. */
internal val IrSimpleFunction.siblingOrigin: SiblingOrigin?
  get() = (metadata as? FirMetadataSource.Function)?.fir?.siblingOrigin

internal val IrSimpleFunction.firSymbol: FirNamedFunctionSymbol?
  get() = (metadata as? FirMetadataSource.Function)?.fir?.symbol as? FirNamedFunctionSymbol

internal fun IrDeclaration.isGeneratedWith(key: GeneratedDeclarationKey): Boolean =
  (origin as? IrDeclarationOrigin.GeneratedByPlugin)?.pluginKey == key
