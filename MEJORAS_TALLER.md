# Mejoras del Taller 2

## Cambios técnicos

- `PoliticaBuilder.agregarRegla[R]` solicita un `Evaluador[R]` y adapta las representaciones admitidas a la lista de funciones de la política. `exigir` delega en la instancia de ternas para construir los resultados.
- `exigirEdadMinima` valida un umbral constante mediante `inline if` y emite un diagnóstico si es negativo. La comparación con la edad del cliente se ejecuta al validar el pedido.
- `CuponValido.unapply` usa `Locale.ROOT` para que la normalización de los códigos sea independiente del idioma configurado en la JVM.
- Las tres pruebas originales siguen en la suite. Los casos añadidos verifican las reglas por separado, el orden y los motivos de los fallos, la composición con `+`, ambos formatos de regla y tres rechazos estáticos. La versión con condiciones directas se contrasta con la política en 72 combinaciones.

## Verificación

`sbt clean test` aprobó 15 pruebas, con cero fallos y errores. `sbt run` imprimió `Cupon valido (VIP10)`, `Valido?: true` y tres resultados `OK`. En Windows se ejecutaron las tareas con el lanzador oficial de sbt 1.10.6, invocado mediante Java.

## Experimento de compilación

Se midieron tres rondas en Windows NT 10.0.26300, con 8 procesadores lógicos visibles, Temurin 21.0.13+9, Scala 3.3.4 y sbt 1.10.6. Las dependencias ya estaban en caché. Cada observación arrancó una JVM nueva. El tiempo de pared incluye arranque y carga del proyecto. El tiempo de sbt corresponde al último `Total time` de cada invocación, con resolución de segundos, y en la compilación limpia corresponde a `compile` tras `clean`.

| Ronda | Limpia, pared / sbt (s) | Incremental sin cambios, pared / sbt (s) | Incremental con edición, pared / sbt (s) |
| --- | ---: | ---: | ---: |
| 1 | 13,61 / 7 | 6,31 / 1 | 9,92 / 5 |
| 2 | 12,97 / 7 | 6,35 / 1 | 10,63 / 5 |
| 3 | 12,66 / 7 | 5,46 / 1 | 8,89 / 4 |
| Mediana | 12,97 / 7 | 6,31 / 1 | 9,92 / 5 |

En las tres rondas, sbt compiló tres fuentes en limpio, reutilizó los resultados de compilación sin cambios y recompiló una fuente después de editar el literal.

### Cómo repetir el experimento

Partir de un árbol de trabajo limpio con las dependencias ya descargadas. En cada ronda ejecutar `sbt clean compile` y luego `sbt compile` sin modificar archivos. Cambiar únicamente el literal `Estado cupon:` por `Estado del cupon:` en `Main.scala`, ejecutar nuevamente `sbt compile` y restaurar el archivo antes de la siguiente ronda. Ejecutar los tres comandos en procesos separados. Con el JAR oficial usado en este experimento, cada invocación fue de la forma:

```powershell
$reloj = [Diagnostics.Stopwatch]::StartNew()
java '-Dsbt.supershell=false' '-Dsbt.log.noformat=true' -jar .tools/sbt-launch-1.10.6.jar clean compile
$reloj.Stop()
$reloj.Elapsed.TotalSeconds
```

Para los escenarios incrementales se sustituye `clean compile` por `compile`. Registrar la cantidad de fuentes que sbt anuncia y el último tiempo de tarea. Si la invocación falla, conservar el diagnóstico y excluirla de la muestra.

La edición afecta al cuerpo de un único archivo. Cambiar una firma pública o un método `inline` puede invalidar más fuentes. Tres rondas en una máquina ofrecen una observación local, con posibles variaciones por el estado del sistema, caché del sistema operativo y arranque de la JVM. El experimento mide las fuentes principales y excluye compilación y ejecución de pruebas. Tampoco estima el rendimiento de validación ni compara tiempos de compilación contra una segunda implementación.

## Recomendaciones para el informe académico

1. Presentar el lexer, el parser, el AST y el Typer como componentes del compilador de Scala. Relacionar el AST de Scala con la representación en ejecución formada por `Politica` y sus funciones.
2. Mostrar una función y una terna aceptadas con sus instancias `given`. Incluir el diagnóstico de una terna cuyo predicado recibe `String` y el de un umbral negativo en la variante `inline`.
3. Comparar el comportamiento con condiciones directas mediante el mismo contrato de salida. Si interesa medir rendimiento de ejecución, preparar ambos validadores con resultados equivalentes y usar un benchmark con calentamiento y varias JVM.
4. Adjuntar la salida de la suite, el protocolo de medición y los datos por ronda. Distinguir el tiempo de pared del tiempo de tarea que reporta sbt.
