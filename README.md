# Taller 2 de Lenguajes de Programación

Universidad Católica del Norte. Prototipo de un DSL interno en Scala 3 para validar pedidos por monto, edad y cupón. Las políticas se escriben con la gramática de Scala y se evalúan sobre valores `Pedido` en la JVM. El proyecto carece de un lexer, un parser textual y un AST propios.

## Instalación y ejecución

Instala un JDK 21 y el lanzador de sbt. El proyecto selecciona sbt 1.10.6 en `project/build.properties`, y declara Scala 3.3.4 y MUnit 1.0.2 en `build.sbt`. La primera ejecución requiere acceso a los repositorios o una caché de dependencias disponible. [Instalación oficial de sbt](https://www.scala-sbt.org/1.x/docs/Setup.html)

Desde la raíz del repositorio, ejecuta:

```sh
java -version
sbt clean test
sbt run
```

## Arquitectura

| Archivo | Responsabilidad |
| --- | --- |
| `ModeloYTypeClass.scala` | Define `Pedido`, `ResultadoRegla`, el contrato `Evaluador[-R]` y sus instancias. |
| `SintaxisYExtractores.scala` | Define las extensiones de `Pedido`, el extractor de cupones, el builder y las políticas. |
| `Main.scala` | Construye y ejecuta una política de ejemplo. |
| `ReglasDslSpec.scala` | Verifica el comportamiento, la equivalencia con condiciones y el rechazo de expresiones incompatibles. |

```mermaid
flowchart LR
    A["Bloque politica"] --> B["PoliticaBuilder"]
    G["Funciones y ternas"] --> B
    E["Instancias given de Evaluador"] --> B
    B --> C["Politica y lista de funciones"]
    P["Pedido"] --> D["validar"]
    C --> D
    D --> R["Lista ordenada de ResultadoRegla"]
    R --> V["esValido: todas aprobadas"]
```

`politica` ejecuta el bloque de configuración y construye una política inmutable. `+` agrega una función al final y devuelve una nueva política. `validar` evalúa todas las reglas en orden y entrega sus resultados. `esValido` comprueba si todas fueron aprobadas. Una política vacía aprueba por definición de `forall`.

## Flujo de compilación

```mermaid
flowchart LR
    A["Fuente .scala con el DSL"] --> B["Lexer de Scala"]
    B -->|Tokens| C["Parser de Scala"]
    C -->|AST sin tipar| D["Typer de Scala"]
    D -->|AST tipado| E["Fases posteriores y bytecode"]
    E --> F["JVM: construye y evalúa políticas"]
```

El lexer reconoce los tokens de Scala. El parser aplica la gramática de Scala, incluida la indentación significativa, las aplicaciones de métodos y las expresiones infijas. El Typer verifica, por ejemplo, que el argumento de `+` sea compatible con `Pedido => ResultadoRegla` y busca un `given Evaluador[R]` al registrar una regla con `agregarRegla`. Durante la compilación se expande la llamada `inline` y se comprueba su umbral. En ejecución, la representación de una política consiste en funciones y `CuponValido.unapply` normaliza y busca el código recibido. [Sintaxis de Scala 3](https://docs.scala-lang.org/scala3/reference/syntax.html) · [Metaprogramación](https://docs.scala-lang.org/scala3/reference/metaprogramming/)

## Type Classes y uso

`Evaluador[-R]` define cómo convertir una regla de tipo `R` y un pedido en un resultado. Su contravarianza permite usar un evaluador de un supertipo cuando se pide evaluar un subtipo. El objeto compañero ofrece dos instancias `given`: una invoca una función que ya devuelve el resultado y la otra evalúa el predicado de una terna `(nombre, predicado, mensajeError)` y construye el resultado. `agregarRegla` recibe esa instancia mediante `using`, `exigir` reutiliza el evaluador de ternas y `Politica.validar` obtiene el de funciones mediante `summon`. [Abstracciones contextuales](https://docs.scala-lang.org/scala3/book/ca-contextual-abstractions-intro.html) · [Métodos de extensión](https://docs.scala-lang.org/scala3/reference/contextual/extension-methods.html) · [Extractores](https://docs.scala-lang.org/scala3/reference/changed-features/pattern-matching.html)

```scala
import dslreglas.*

val compra = politica("Compra"): b =>
  b.agregarRegla(("Monto", (p: Pedido) => p.tieneMontoMinimo(1000.0), "Monto insuficiente"))
  b.exigirEdadMinima(18)
  b.exigir("Cupón opcional válido") {
    case Pedido(_, _, None)           => true
    case Pedido(_, _, CuponValido(_)) => true
    case _                            => false
  }("Cupón no reconocido")

val compraConTope = compra + ((p: Pedido) =>
  ResultadoRegla("Tope", p.monto <= 5000.0, "Revisar monto máximo")
)

val pedido = Pedido(2500.0, 21, Some(" vip10 "))
assert(compraConTope.esValido(pedido))
assert(pedido.estadoCupon == "Cupon valido (VIP10)")
```

`exigirEdadMinima` usa `inline if` y `scala.compiletime.error` para rechazar valores negativos al compilar. Para umbrales calculados en ejecución se puede usar `exigir` con `esMayorDe`. [Inline](https://docs.scala-lang.org/scala3/reference/metaprogramming/inline.html) · [Operaciones en tiempo de compilación](https://docs.scala-lang.org/scala3/guides/macros/compiletime.html)

## Comparación con condiciones directas

```scala
import dslreglas.Pedido
import java.util.Locale

def esValidoDirecto(p: Pedido): Boolean =
  val permitidos = Set("VIP10", "ESTUDIANTE20", "VERANO15")
  p.monto >= 1000.0 && p.edadCliente >= 18 &&
    p.cupon.forall(c => permitidos.contains(c.trim.toUpperCase(Locale.ROOT)))
```

Esta versión devuelve un booleano y `&&` interrumpe la evaluación al detectar el primer fallo. Para ofrecer el contrato de `validar`, la versión directa tendría que evaluar las tres condiciones y acumular un resultado con nombre y motivo por cada una. El DSL concentra ese protocolo en el evaluador y permite reutilizar o anexar reglas. Las condiciones directas resultan compactas para una decisión fija de tipo sí/no. La suite compara la decisión global y los booleanos por regla en 72 combinaciones de monto, edad y cupón.

## Pruebas y rendimiento

`sbt clean test` aprobó 15 pruebas, con cero fallos y errores. `sbt run` validó el pedido de ejemplo y reportó tres reglas aprobadas.

Las pruebas cubren límites de monto y edad, cupones opcionales y normalizados, el orden de composición, múltiples fallos y evaluación mediante funciones y ternas. `typeCheckErrors` verifica diagnósticos para predicados sobre un tipo incompatible, funciones que devuelven el tipo incorrecto y umbrales de edad negativos.

En tres rondas, la mediana de tiempo de pared fue de **12,97 s** para la compilación limpia de las tres fuentes principales, **6,31 s** para la incremental sin cambios y **9,92 s** para la incremental tras editar una fuente. El arranque de sbt y la carga del proyecto forman parte del tiempo de pared. El [resumen técnico](MEJORAS_TALLER.md) detalla el protocolo, los tiempos de tarea y los límites del experimento. Los datos corresponden a una máquina y al flujo de compilación de las fuentes principales. Quedan fuera el rendimiento de ejecución y el costo aislado de `inline`.

## Limitaciones

- Los importes usan `Double`. Una aplicación monetaria debería definir precisión y redondeo de forma explícita.
- Los cupones se validan contra un catálogo fijo. `trim` elimina los caracteres de borde contemplados por Java y `Locale.ROOT` da una conversión a mayúsculas independiente de la configuración regional.
- El operador `+` recibe una regla. Para combinar políticas completas se debe decidir cómo ensamblar sus listas de reglas y qué nombre dar al resultado.
- Las garantías estáticas cubren tipos y el umbral constante de la variante `inline`. La aprobación de cada pedido depende de sus valores durante la ejecución.
