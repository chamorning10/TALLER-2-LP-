package dslreglas

import java.util.Locale
import scala.compiletime.error

object CuponValido:
  private val cuponesPermitidos = Set("VIP10", "ESTUDIANTE20", "VERANO15")

  def unapply(cuponOpt: Option[String]): Option[String] =
    cuponOpt.map(_.trim.toUpperCase(Locale.ROOT)).filter(cuponesPermitidos.contains)

final case class Politica(
    nombre: String,
    reglas: List[Pedido => ResultadoRegla]
):
  infix def +(nuevaRegla: Pedido => ResultadoRegla): Politica =
    copy(reglas = reglas :+ nuevaRegla)

  def validar(pedido: Pedido): List[ResultadoRegla] =
    reglas.map(r => summon[Evaluador[Pedido => ResultadoRegla]].evaluar(r, pedido))

  def esValido(pedido: Pedido): Boolean =
    validar(pedido).forall(_.aprobada)

def politica(nombre: String)(init: PoliticaBuilder => Unit): Politica =
  val builder = new PoliticaBuilder(nombre)
  init(builder)
  builder.construir()

final class PoliticaBuilder(nombre: String):
  private var acumulador: List[Pedido => ResultadoRegla] = Nil

  def agregar(regla: Pedido => ResultadoRegla): Unit =
    acumulador = acumulador :+ regla

  def agregarRegla[R](regla: R)(using evaluador: Evaluador[R]): Unit =
    agregar(pedido => evaluador.evaluar(regla, pedido))

  def exigir(descripcion: String)(predicado: Pedido => Boolean)(errorMsg: String): Unit =
    agregarRegla((descripcion, predicado, errorMsg))

  inline def exigirEdadMinima(inline edad: Int): Unit =
    inline if edad < 0 then error("La edad minima no puede ser negativa")
    else exigir("Edad minima")(_.esMayorDe(edad))(s"El cliente debe tener $edad anos o mas")

  def construir(): Politica = Politica(nombre, acumulador)

extension (p: Pedido)
  def tieneMontoMinimo(minimo: Double): Boolean = p.monto >= minimo
  def esMayorDe(edad: Int): Boolean = p.edadCliente >= edad
  def estadoCupon: String = p.cupon match
    case CuponValido(codigo) => s"Cupon valido ($codigo)"
    case Some(otro)         => s"Cupon invalido ($otro)"
    case None               => "Sin cupon"
