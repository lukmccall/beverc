// Captures a trivial template and checks the rendered model.
import beverc.*
import beverc.model.FunctionTemplate

@Template
fun greeting(name: String): String = "Hello, $name!"

private val EXPECTED = """
(template "greeting" PUBLIC false false
  ()
  _
  ((param (value#1 "name") (class "kotlin/String" () false) false _ false false _))
  (class "kotlin/String" () false)
  (block
    (
      (return fun
        (concat
          (
            (const STRING "Hello, " (class "kotlin/String" () false))
            (get (value#1 "name"))
            (const STRING "!" (class "kotlin/String" () false)))
          (class "kotlin/String" () false))))
    (class "kotlin/Unit" () false)
    _
    false)
  false)
""".trim()

fun box(): String {
  // A template is still an ordinary function...
  if (greeting("Bob") != "Hello, Bob!") return "Fail: template is not callable"
  // ...and template() returns its captured model.
  val t: FunctionTemplate = template(::greeting)
  if (t.name != "greeting") return "Fail: name ${t.name}"
  val rendered = t.render()
  return if (rendered == EXPECTED) "OK" else "Fail, rendered:\n$rendered"
}
