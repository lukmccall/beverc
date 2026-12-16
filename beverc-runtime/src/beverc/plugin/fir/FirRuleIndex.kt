package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.MemberFunctionSpec
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

internal val FirClassSymbol<*>.isPluginGenerated: Boolean
  get() = origin is FirDeclarationOrigin.Plugin

/** One set of rule matches per class, shared by FIR's name and declaration queries. */
internal class FirRuleIndex(private val session: FirSession, private val plugin: BevercPlugin) {
  private val byOwner = session.firCachesFactory.createCache(::ClassRules)

  operator fun get(owner: FirClassSymbol<*>): ClassRules = byOwner.getValue(owner)

  val topLevelClasses: Map<ClassId, GeneratedClass> by lazy {
    buildMap {
      for (rule in plugin.topLevelClassRules) {
        for (owner in rule.selector.candidates(session)) {
          if (owner.isPluginGenerated || !rule.selector.matches(session, owner)) continue

          val context = byOwner.getValue(owner).context
          for (spec in rule.topLevelClasses) {
            val id = spec.classId(context.classInfo)
            check(id !in this) { "beverc: top-level class $id is generated for two classes" }
            put(id, GeneratedClass(spec, context))
          }
        }
      }
    }
  }

  inner class ClassRules(private val owner: FirClassSymbol<*>) {
    val context = MemberContext(session, owner)
    private val matches by lazy { plugin.declarationRules.filter { it.selector.matches(session, owner) } }

    val functions: Map<Name, List<MemberFunctionSpec>> by lazy {
      when (owner.classKind) {
        ClassKind.CLASS, ClassKind.OBJECT -> matches.flatMap { it.functions }.groupBy { Name.identifier(it.name) }
        else -> emptyMap()
      }
    }

    val siblings by lazy { plugin.siblingsFor(context) }

    val nestedShapes by lazy {
      if (owner.isPluginGenerated) {
        emptyList()
      } else {
        context.nestedShapes(matches.flatMap { it.classes })
      }
    }

    val nestedClasses by lazy { context.nestedDeclarations(nestedShapes) }
    val shapes by lazy { shapesFor(owner) }

    val callableNames: Set<Name> by lazy {
      buildSet {
        addAll(functions.keys)
        for (shape in shapes) {
          addAll(shape.callableNames(owner))
        }
        addAll(siblings.keys)
      }
    }
  }

  private fun shapesFor(owner: FirClassSymbol<*>): List<GeneratedClass> {
    if (!owner.isPluginGenerated && !owner.isCompanion) {
      return emptyList()
    }

    val outerId = owner.classId.outerClassId
    if (outerId == null) {
      val generated = topLevelClasses[owner.classId]
        ?: return emptyList()
      return if (generated.matches(owner)) {
        listOf(generated)
      } else {
        emptyList()
      }
    }

    val outer = outerId.toSymbol(session) as? FirClassSymbol<*>
      ?: return emptyList()

    return this[outer].nestedShapes.filter { it.matches(owner) }
  }
}
