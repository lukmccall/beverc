// Mirrors and dynamic accesses are captured as late-bound (by-name) accesses; captureDynamic.generated.txt shows them.
import beverc.*
import beverc.model.TType

@Mirror
interface HasCounter {
  var counter: Int
  fun bump(by: Int): Int
}

@Mirror("com.example.Point")
interface PointMirror {
  val x: Int
}

@Template
fun HasCounter.touch(point: PointMirror): String {
  counter = counter + bump(1)
  val other = newInstance("com.example.Point", 1) as PointMirror
  return "${point.x + other.x} ${getMember<String>("label")} ${objectInstance("com.example.Registry").isInstanceOf("com.example.Base")}"
}

fun box(): String {
  val t = template(HasCounter::touch)
  // The unnamed mirror stands for the owner class, the named one for its class.
  if (t.receiverType != TType.This(false)) return "Fail: receiver ${t.receiverType}"
  if (t.regularParameters.single().type != TType.Named("com.example.Point", emptyList(), false)) return "Fail: param type"
  return "OK"
}
