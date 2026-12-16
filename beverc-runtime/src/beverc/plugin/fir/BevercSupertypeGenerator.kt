package beverc.plugin.fir

import beverc.fir.bind
import beverc.fir.supertypesOf
import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.SupertypeSpec
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.extensions.FirSupertypeGenerationExtension
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef

/**
 * Adds the supertypes requested by [plugin]. [BevercPlugin.registerExtensions] registers this generator
 * when the plugin has supertype rules. Custom FIR registrars should register [BevercSelectorRegistrar]
 * before this generator or its subclass.
 */
public open class BevercSupertypeGenerator(
  session: FirSession,
  plugin: BevercPlugin,
) : FirSupertypeGenerationExtension(session) {
  // FIR asks whether to transform a class before asking for its supertypes.
  private val specsByOwner = session
    .firCachesFactory
    .createCache { owner: FirClassSymbol<*> ->
      if (owner.isPluginGenerated) {
        return@createCache emptyList()
      }

      plugin
        .supertypeRules
        .filter { it.selector.matches(session, owner) }
        .flatMap { it.supertypes }
    }

  override fun needTransformSupertypes(declaration: FirClassLikeDeclaration): Boolean {
    return declaration is FirClass && specsByOwner.getValue(declaration.symbol).isNotEmpty()
  }

  override fun computeAdditionalSupertypes(
    classLikeDeclaration: FirClassLikeDeclaration,
    resolvedSupertypes: List<FirResolvedTypeRef>,
    typeResolver: TypeResolveService,
  ): List<ConeKotlinType> {
    if (classLikeDeclaration !is FirClass) {
      return emptyList()
    }

    val owner = classLikeDeclaration.symbol
    val context = MemberContext(session, owner)
    val collector = SupertypeCollector(context, resolvedSupertypes)
    for (spec in specsByOwner.getValue(owner)) {
      when (spec) {
        is SupertypeSpec.Named -> collector.addNamed(spec)
        is SupertypeSpec.Shaped -> {
          val shape = spec.shape.bind(spec.typeArguments(context))
          supertypesOf(shape).forEach(collector::add)
        }
      }
    }

    classLikeDeclaration.recordSupertypeProblems(collector.problems)
    return collector.types
  }
}
