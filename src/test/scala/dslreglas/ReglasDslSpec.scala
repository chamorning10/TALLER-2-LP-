package dslreglas

import java.util.Locale
import munit.FunSuite
import scala.compiletime.testing.typeCheckErrors

class ReglasDslSpec extends FunSuite:

  val reglasBase: Politica = politica("Reglas de Pedido"): b =>
    b.exigir("Monto minimo")(_.tieneMontoMinimo(1000.0))("Monto insuficiente")
    b.exigir("Mayoria de edad")(_.esMayorDe(18))("Menor de edad")
    b.exigir("Cupon valido") {
      case Pedido(_, _, None)           => true
      case Pedido(_, _, CuponValido(_)) => true
      case _                            => false
    }("Cupon no reconocido")

  test("Caso valido: pedido con monto alto, adulto y cupon valido en minusculas"):
    val p = Pedido(monto = 5000.0, edadCliente = 30, cupon = Some("estudiante20"))
    assertEquals(reglasBase.esValido(p), true)
    assertEquals(p.estadoCupon, "Cupon valido (ESTUDIANTE20)")

  test("Caso limite: valores exactos en el borde (monto 1000.0, edad 18, sin cupon)"):
    val p = Pedido(monto = 1000.0, edadCliente = 18, cupon = None)
    assertEquals(reglasBase.esValido(p), true)
    assertEquals(p.estadoCupon, "Sin cupon")

  test("Caso erroneo: monto bajo, edad bajo el limite y cupon invalido"):
    val p = Pedido(monto = 999.99, edadCliente = 17, cupon = Some("NOEXISTE"))
    assertEquals(reglasBase.esValido(p), false)
    val fallos = reglasBase.validar(p).filterNot(_.aprobada)
    assertEquals(fallos.size, 3)
    assertEquals(fallos.map(_.motivo), List(
      "Monto minimo: Monto insuficiente",
      "Mayoria de edad: Menor de edad",
      "Cupon valido: Cupon no reconocido"
    ))

  test("Monto inferior y superior al minimo con los demas datos validos"):
    val pedido = Pedido(999.99, 18, None)
    assertEquals(reglasBase.validar(pedido).map(_.aprobada), List(false, true, true))
    assert(reglasBase.esValido(pedido.copy(monto = 1000.01)))

  test("Edad minima inclusiva con monto valido"):
    val pedido = Pedido(1000.0, 17, None)
    assertEquals(reglasBase.validar(pedido).map(_.aprobada), List(true, false, true))
    assert(reglasBase.esValido(pedido.copy(edadCliente = 18)))

  test("Cupones invalidos, vacios y compuestos solo por espacios"):
    for codigo <- List("DESCONOCIDO", "", "   ", "VIP 10") do
      val pedido = Pedido(1000.0, 18, Some(codigo))
      assertEquals(pedido.estadoCupon, s"Cupon invalido ($codigo)")
      assertEquals(reglasBase.validar(pedido).map(_.aprobada), List(true, true, false))

  test("El extractor normaliza minusculas y espacios en los extremos"):
    val pedido = Pedido(1000.0, 18, Some("  vip10  "))
    assertEquals(CuponValido.unapply(pedido.cupon), Some("VIP10"))
    assertEquals(pedido.estadoCupon, "Cupon valido (VIP10)")
    assert(reglasBase.esValido(pedido))

  test("Una politica con cupon opcional aprueba un pedido sin cupon"):
    val pedido = Pedido(1000.0, 18, None)
    assertEquals(CuponValido.unapply(pedido.cupon), None)
    assertEquals(reglasBase.validar(pedido).last, ResultadoRegla("Cupon valido", true, "Cupon valido: OK"))

  test("El operador + anexa reglas en orden y conserva la politica base"):
    val pedido = Pedido(1000.0, 18, None)
    val exigirCupon = (p: Pedido) => ResultadoRegla("Cupon obligatorio", p.cupon.nonEmpty, "Debe indicar cupon")
    val extra = politica("Adicional"): b =>
      b.agregar(exigirCupon)
    val compuesta = (reglasBase + extra.reglas.head) + (_ => ResultadoRegla("Auditoria", true, "OK"))
    val base = reglasBase.validar(pedido)
    assertEquals(base.size, 3)
    assertEquals(compuesta.nombre, reglasBase.nombre)
    assertEquals(compuesta.validar(pedido), base ++ extra.validar(pedido) :+ ResultadoRegla("Auditoria", true, "OK"))
    assert(!compuesta.esValido(pedido))

  test("Evaluador resuelve funciones y ternas y el builder acepta ambos formatos"):
    val pedido = Pedido(1000.0, 18, None)
    val funcion: Pedido => ResultadoRegla = p => ResultadoRegla("Monto", p.tieneMontoMinimo(1000.0), "Manual")
    val terna: (String, Pedido => Boolean, String) = ("Edad", _.esMayorDe(21), "Edad insuficiente")
    val monto = ResultadoRegla("Monto", true, "Manual")
    val edad = ResultadoRegla("Edad", false, "Edad: Edad insuficiente")
    assertEquals(summon[Evaluador[Pedido => ResultadoRegla]].evaluar(funcion, pedido), monto)
    assertEquals(summon[Evaluador[(String, Pedido => Boolean, String)]].evaluar(terna, pedido), edad)
    val combinada = politica("Mixta"): b =>
      b.agregarRegla(funcion)
      b.agregarRegla(terna)
    assertEquals(combinada.validar(pedido), List(monto, edad))

  test("agregarRegla rechaza una terna con predicado sobre String"):
    val errores = typeCheckErrors("""
      import dslreglas.*
      new PoliticaBuilder("Prueba").agregarRegla(("Edad", (_: String) => true, "Error"))
    """)
    assert(errores.exists(_.message.contains("Evaluador")), errores.mkString("\n"))

  test("El operador + rechaza una funcion que devuelve Boolean"):
    val errores = typeCheckErrors("""
      import dslreglas.*
      Politica("Prueba", Nil) + ((_: Pedido) => true)
    """)
    assert(errores.exists(_.message.contains("ResultadoRegla")), errores.mkString("\n"))

  test("La regla inline acepta una edad constante y respeta el umbral"):
    val edades = politica("Edad"): b =>
      b.exigirEdadMinima(18)
    assert(!edades.esValido(Pedido(1000.0, 17, None)))
    assert(edades.esValido(Pedido(1000.0, 18, None)))

  test("La regla inline rechaza una edad minima negativa"):
    val errores = typeCheckErrors("""
      import dslreglas.*
      new PoliticaBuilder("Prueba").exigirEdadMinima(-1)
    """)
    assert(errores.exists(_.message.contains("La edad minima no puede ser negativa")), errores.mkString("\n"))

  test("La politica y las condiciones directas producen los mismos resultados"):
    val codigos = Set("VIP10", "ESTUDIANTE20", "VERANO15")
    for
      monto <- List(999.99, 1000.0, 1000.01, Double.NaN)
      edad <- List(17, 18, 19)
      cupon <- List(None, Some(""), Some("   "), Some("DESCONOCIDO"), Some("  vip10  "), Some("verano15"))
    do
      val pedido = Pedido(monto, edad, cupon)
      val condiciones = List(
        monto >= 1000.0,
        edad >= 18,
        cupon.forall(codigo => codigos.contains(codigo.trim.toUpperCase(Locale.ROOT)))
      )
      assertEquals(reglasBase.validar(pedido).map(_.aprobada), condiciones, pedido.toString)
      assertEquals(reglasBase.esValido(pedido), condiciones.forall(identity), pedido.toString)
