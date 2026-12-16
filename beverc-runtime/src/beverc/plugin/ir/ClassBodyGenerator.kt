package beverc.plugin.ir

import beverc.ir.BevercTemplateException
import beverc.ir.IrTemplates
import beverc.model.FunctionTemplate
import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.context.IrClassContext
import beverc.plugin.dsl.rule.MemberRule
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.isGeneratedWith
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irGetField
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createExpressionBody
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.ClassId

internal class ClassBodyGenerator(
  plugin: BevercPlugin?,
  private val pluginContext: IrPluginContext,
) : IrVisitorVoid() {
  private val rules = plugin?.irClassRules.orEmpty()
  private val needsTopLevelClasses = !plugin?.topLevelClassRules.isNullOrEmpty()
  private val topLevelClasses = mutableMapOf<ClassId, IrClass>()
  private val selected = mutableListOf<Pair<MemberRule, IrClass>>()

  fun generateBodies(module: IrModuleFragment) {
    if (rules.isEmpty()) {
      return
    }

    // Collect all matches before a body or an IR block can modify the module.
    module.acceptChildrenVoid(this)
    for ((rule, owner) in selected) {
      if (rule.classes.isEmpty()) {
        continue
      }

      val context = IrClassContext(owner, pluginContext)
      for (spec in rule.classes) {
        val generated = context.findGeneratedClass(spec)
          ?: continue
        context.fillMembers(generated, spec)
      }
    }
  }

  fun runIrBlocks() {
    for ((rule, owner) in selected) {
      if (rule.irBlocks.isEmpty()) {
        continue
      }

      val context = IrClassContext(owner, pluginContext)
      for (block in rule.irBlocks) {
        block(context)
      }
    }
  }

  override fun visitElement(element: IrElement) {
    element.acceptChildrenVoid(this)
  }

  override fun visitClass(declaration: IrClass) {
    if (needsTopLevelClasses && declaration.parent is IrFile) {
      declaration.classId?.let { topLevelClasses[it] = declaration }
    }

    if (declaration.origin !is IrDeclarationOrigin.GeneratedByPlugin) {
      for (rule in rules) {
        if (rule.selector.matches(declaration)) {
          selected += rule to declaration
        }
      }
    }

    super.visitClass(declaration)
  }

  private fun IrClassContext.findGeneratedClass(spec: ClassSpec): IrClass? {
    return when (spec) {
      is ClassSpec.Nested -> owner.declarations.asSequence().filterIsInstance<IrClass>()
        .firstOrNull { it.name == spec.name && it.isGeneratedWith(spec.key) }

      is ClassSpec.Companion -> companion
      is ClassSpec.TopLevel -> topLevelClasses[spec.classId(classInfo)]
    }
  }

  private fun IrClassContext.fillMembers(generated: IrClass, spec: ClassSpec) {
    for (member in generated.declarations.toList()) {
      if (!member.isGeneratedWith(spec.key)) continue

      when (member) {
        is IrConstructor -> if (member.body == null) {
          IrTemplates.constructorBody(member, spec.constructorBody?.invoke(this), pluginContext)
        }

        is IrProperty -> {
          val initializer = spec.propertyInitializers[member.name.asString()]
            ?: continue

          initializeProperty(member, initializer())
        }

        is IrSimpleFunction -> {
          val body = spec.functionBodies[member.name.asString()]
            ?: continue

          IrTemplates.replaceBody(member, body(), pluginContext)
        }

        else -> Unit
      }
    }
  }

  private fun initializeProperty(property: IrProperty, template: FunctionTemplate) {
    val field = property.backingField
      ?: throw BevercTemplateException("beverc: property '${property.name}' has no backing field")

    val expression = IrTemplates.expression(template, field, pluginContext)
    val initializer = field.initializer
    if (initializer == null) {
      field.initializer = pluginContext.irFactory.createExpressionBody(expression)
    } else {
      // Preserve the original initializer's source position.
      initializer.expression = expression
    }

    val getter = property.getter
      ?: return
    if (getter.body != null) {
      return
    }

    getter.body = DeclarationIrBuilder(
      generatorContext = pluginContext,
      symbol = getter.symbol
    ).irBlockBody {
      val receiver = getter.dispatchReceiverParameter?.let { irGet(it) }
      +irReturn(irGetField(receiver, field))
    }
  }
}
