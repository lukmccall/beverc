package beverc.plugin.fir

import beverc.plugin.bevercPlugin
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.PrivateSessionConstructor
import org.jetbrains.kotlin.fir.SessionConfiguration
import org.jetbrains.kotlin.fir.caches.FirCachesFactory
import org.jetbrains.kotlin.fir.caches.FirThreadUnsafeCachesFactory
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.predicate.AbstractPredicate
import org.jetbrains.kotlin.fir.java.FirCliSession
import org.jetbrains.kotlin.name.FqName
import kotlin.test.Test
import kotlin.test.assertEquals

class SelectorRegistrationTest {
  @Test
  @OptIn(PrivateSessionConstructor::class, SessionConfiguration::class)
  fun `declaration and supertype generators share one selector registration`() {
    val plugin = bevercPlugin {
      classesAnnotatedWith("test.Marker") {
        supertypes("test.Named")
      }
    }
    val session = FirCliSession(FirSession.Kind.Source)
    session.register(FirCachesFactory::class, FirThreadUnsafeCachesFactory)

    // Record each registration before FIR merges annotation names into a set.
    val registered = mutableListOf<AbstractPredicate<*>>()
    val registrar = object : FirDeclarationPredicateRegistrar() {
      override fun register(vararg predicates: AbstractPredicate<*>) {
        registered += predicates
      }

      override fun register(predicates: Collection<AbstractPredicate<*>>) {
        registered += predicates
      }
    }
    val extensions = BevercFirExtensionRegistrar(plugin).configure().extensions
    for (factory in extensions.values.flatten()) {
      with(factory.create(session)) { registrar.registerPredicates() }
    }
    assertEquals(listOf(FqName("test.Marker")), registered.flatMap { it.annotations })
  }
}
