package beverc.plugin.dsl.context

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol

/** The function a sibling is generated for, in the FIR phase. */
public class SiblingContext internal constructor(
  public val session: FirSession,
  public val owner: FirClassSymbol<*>,
  /** The selected function. */
  public val original: FirNamedFunctionSymbol,
)
