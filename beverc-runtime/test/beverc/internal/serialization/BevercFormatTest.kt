package beverc.internal.serialization

import beverc.model.ModelNode
import beverc.model.expr.TExpr
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BevercFormatTest {
  @OptIn(ExperimentalSerializationApi::class)
  @Test
  fun `every subclass of TExpr is registered as a ModelNode`() {
    // The sealed descriptor's `value` element lists the serial name of every subclass.
    val subclasses = TExpr.serializer().descriptor.getElementDescriptor(1).elementNames.toList()
    assertTrue(subclasses.isNotEmpty())

    for (serialName in subclasses) {
      assertNotNull(
        BevercFormat.serializersModule.getPolymorphic(ModelNode::class, serialName),
        "$serialName is not registered in BevercFormat.serializersModule"
      )
    }
  }
}
