package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.context.SiblingContext
import beverc.plugin.dsl.rule.MemberRule
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.dsl.spec.MemberFunctionSpec
import beverc.plugin.dsl.spec.SiblingSpec
import beverc.plugin.selection.toClassInfo
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import java.util.concurrent.ConcurrentHashMap

internal val FirClassSymbol<*>.isPluginGenerated: Boolean
  get() = origin is FirDeclarationOrigin.Plugin

private fun FirClassSymbol<*>.isGeneratedWith(key: GeneratedDeclarationKey): Boolean {
  return (origin as? FirDeclarationOrigin.Plugin)?.key == key
}

/** A shape applied to a generated class or to a companion declared by the user. */
internal class GeneratedClass(
  val spec: ClassSpec,
  val owner: FirClassSymbol<*>,
  val declaresConstructors: Boolean = true,
)

internal class Sibling(val spec: SiblingSpec, val context: SiblingContext) {
  val name = spec.name(context)
}

/**
 * FIR asks for names before it asks for declarations, often once per name. Match the rules once per
 * class and session. Leave type arguments and templates to the declaration generation callbacks.
 */
@OptIn(SymbolInternals::class, DirectDeclarationsAccess::class)
internal class FirRuleIndex(private val session: FirSession, private val plugin: BevercPlugin) {
  private class Members(rules: List<MemberRule>) {
    val functions = rules
      .flatMap { it.functions }
      .groupBy { Name.identifier(it.name) }

    val classes = rules.flatMap { it.classes }
  }

  private val members = ConcurrentHashMap<FirClassSymbol<*>, Members>()
  private val generated = ConcurrentHashMap<FirClassSymbol<*>, List<GeneratedClass>>()
  private val siblings = ConcurrentHashMap<FirClassSymbol<*>, Map<Name, List<Sibling>>>()

  private fun membersOf(owner: FirClassSymbol<*>): Members {
    return members.getOrPut(owner) {
      Members(plugin.declarationRules.filter { it.selector.matches(session, owner) })
    }
  }

  fun functionsFor(owner: FirClassSymbol<*>): Map<Name, List<MemberFunctionSpec>> {
    return when (owner.classKind) {
      ClassKind.CLASS, ClassKind.OBJECT -> membersOf(owner).functions
      else -> emptyMap()
    }
  }

  fun classSpecsFor(owner: FirClassSymbol<*>): List<ClassSpec> {
    return if (owner.isPluginGenerated) {
      emptyList()
    } else {
      membersOf(owner).classes
    }
  }

  val topLevelClasses: Map<ClassId, GeneratedClass> by lazy {
    buildMap {
      for (rule in plugin.topLevelClassRules) {
        for (owner in rule.selector.candidates(session)) {
          if (owner.isPluginGenerated || !rule.selector.matches(session, owner)) {
            continue
          }

          val info = owner.toClassInfo()
          for (spec in rule.topLevelClasses) {
            val id = spec.classId(info)
            check(id !in this) { "beverc: top-level class $id is generated for two classes" }
            put(id, GeneratedClass(spec, owner))
          }
        }
      }
    }
  }

  fun generatedClasses(symbol: FirClassSymbol<*>): List<GeneratedClass> {
    return generated.getOrPut(symbol) { findGeneratedClasses(symbol) }
  }

  private fun findGeneratedClasses(symbol: FirClassSymbol<*>): List<GeneratedClass> {
    topLevelClasses[symbol.classId]?.let { generated ->
      return if (symbol.isGeneratedWith(generated.spec.key)) {
        listOf(generated)
      } else {
        emptyList()
      }
    }

    val outerId = symbol.classId.outerClassId
      ?: return emptyList()

    val outer = session.symbolProvider.getClassLikeSymbolByClassId(outerId) as? FirClassSymbol<*>
      ?: return emptyList()

    val specs = classSpecsFor(outer)
    val firstCompanion = specs.firstOrNull { it is ClassSpec.Companion }
    return specs.mapNotNull { spec ->
      when (spec) {
        is ClassSpec.Nested -> {
          if (symbol.name != spec.name || !symbol.isGeneratedWith(spec.key)) return@mapNotNull null
          GeneratedClass(spec, outer)
        }

        is ClassSpec.Companion -> {
          if ((symbol as? FirRegularClassSymbol)?.isCompanion != true) {
            return@mapNotNull null
          }
          // Only the first spec creates a companion. Later specs add members to it.
          val created = spec === firstCompanion && symbol.isGeneratedWith(spec.key)
          GeneratedClass(spec, outer, declaresConstructors = created)
        }

        is ClassSpec.TopLevel -> null
      }
    }
  }

  fun siblingsOf(owner: FirClassSymbol<*>): Map<Name, List<Sibling>> {
    if (plugin.siblingRules.isEmpty() || owner.isPluginGenerated) {
      return emptyMap()
    }

    return siblings.getOrPut(owner) { findSiblings(owner).groupBy { it.name } }
  }

  private fun findSiblings(owner: FirClassSymbol<*>): List<Sibling> = buildList {
    val functions = owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
    for (rule in plugin.siblingRules) {
      for (original in functions) {
        if (!rule.selector.matches(session, original)) {
          continue
        }

        val context = SiblingContext(session, owner, original)
        rule
          .siblings
          .map { Sibling(it, context) }
          .forEach(::add)
      }
    }
  }
}
