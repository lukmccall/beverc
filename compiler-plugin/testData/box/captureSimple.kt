// Captures a trivial template; captureSimple.generated.txt shows the model.
import beverc.*
import beverc.model.FunctionTemplate

@Template
fun greeting(name: String): String = "Hello, $name!"

fun box(): String {
  // A template is still an ordinary function...
  if (greeting("Bob") != "Hello, Bob!") return "Fail: template is not callable"
  // ...and template() returns its captured model.
  val t: FunctionTemplate = template(::greeting)
  if (t.name != "greeting") return "Fail: name ${t.name}"
  return "OK"
}
