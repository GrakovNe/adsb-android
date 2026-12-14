package org.grakovne.adsb.adsb

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.round

/**
 * DF17 (Mode S Extended Squitter / ADS-B) decoder.
 *
 * Layouts and formulas follow Junzi Sun's "The 1090 Megahertz Riddle" (mode-s.org),
 * DO-260B and pyModeS v3. Every decoder here is covered by unit tests that run the
 * worked examples from the book, so a wrong bit offset cannot slip through.
 */
object Df17 {
  // ------------------------------------------------------------- identification

  /** ICAO 6-bit character set: A-Z = 1-26, 0-9 = 48-57, space = 32 (low 6 bits of ASCII). */
  private fun char(v: Long): Char =
    when {
      v in 1..26 -> 'A' + (v - 1).toInt()
      v in 48..57 -> '0' + (v - 48).toInt()
      v == 32L -> ' '
      else -> '#'
    }

  data class Callsign(
    val typeCode: Long,
    val ca: Long,
    val text: String,
  )

  fun callsign(word: String): Callsign {
    val bits = Bits.toBits(word)
    val tc = Bits.take(bits, 33, 5)
    val ca = Bits.take(bits, 38, 3)
    val text =
      buildString {
        for (i in 0 until 8) append(char(Bits.take(bits, 41 + 6 * i, 6)))
      }.trimEnd()
    return Callsign(tc, ca, text)
  }

  // ------------------------------------------------------------- altitude

  /**
   * Baro altitude for TC 9-18 (and, empirically, the reserved TC 0): 12-bit field,
   * Q bit selects between 25 ft steps and the Gillham (gray reflected) code.
   */
  fun altitudeBaro(word: String): Long? {
    val alt12 = Bits.take(Bits.toBits(word), 41, 12)
    if (alt12 == 0L) return null
    val q = (alt12 shr 4) and 1
    if (q == 1L) {
      val n = ((alt12 shr 5) shl 4) or (alt12 and 0xF)
      return 25 * n - 1000
    }
    // Q=0: Gillham code, 100 ft steps, explicit prefix XOR per bit.
    val g = alt12 and 0x7FF
    var b = 0L
    for (i in 0 until 11) {
      var acc = 0L
      for (j in 0..i) acc = acc xor ((g shr (10 - j)) and 1L)
      b = (b shl 1) or acc
    }
    return if (b == 0L) null else 100 * b - 1000
  }

  /** TC 20-22: 12-bit GNSS altitude in meters. */
  fun altitudeGnssMeters(word: String): Long = Bits.take(Bits.toBits(word), 41, 12)

  // ------------------------------------------------------------- CPR position

  fun nlZones(lat: Double): Int {
    if (abs(lat) > 87) return 1
    val c = cos(Math.toRadians(lat))
    if (c == 0.0) return 1
    val v = 2 * PI / acos(1 - (1 - cos(PI / 30)) / (c * c))
    return floor(v).toInt().coerceIn(1, 59)
  }

  data class Cpr(
    val latCpr: Double,
    val lonCpr: Double,
    val t: Long,
    val parity: Long,
  )

  fun cprFields(word: String): Cpr {
    val bits = Bits.toBits(word)
    return Cpr(
      latCpr = Bits.take(bits, 55, 17) / 131072.0,
      lonCpr = Bits.take(bits, 72, 17) / 131072.0,
      t = Bits.take(bits, 53, 1),
      parity = Bits.take(bits, 54, 1),
    )
  }

  data class GlobalPosition(
    val latEven: Double,
    val lonEven: Double,
    val latOdd: Double,
    val lonOdd: Double,
  )

  /** Globally unambiguous position from an even+odd CPR pair (book formulas). */
  fun globalPosition(
    evenWord: String,
    oddWord: String,
  ): GlobalPosition? {
    val e = cprFields(evenWord)
    val o = cprFields(oddWord)
    val j = floor(59 * e.latCpr - 60 * o.latCpr + 0.5).toLong()
    var latE = (360.0 / 60) * (Bits.mod(j, 60) + e.latCpr)
    var latO = (360.0 / 59) * (Bits.mod(j, 59) + o.latCpr)
    if (latE >= 270) latE -= 360
    if (latO >= 270) latO -= 360
    val nlE = nlZones(latE)
    val nlO = nlZones(latO)
    if (nlE != nlO) return null // frames from different longitude zones
    val nE = maxOf(nlE, 1)
    val nO = maxOf(nlO, 1)
    val m = floor(e.lonCpr * (nlE - 1) - o.lonCpr * nlE + 0.5).toLong()
    var lonE = (360.0 / nE) * (Bits.mod(m, nE.toLong()) + e.lonCpr)
    var lonO = (360.0 / nO) * (Bits.mod(m, nO.toLong()) + o.lonCpr)
    if (lonE >= 180) lonE -= 360
    if (lonO >= 180) lonO -= 360
    return GlobalPosition(latE, lonE, latO, lonO)
  }

  // ------------------------------------------------------------- velocity

  data class Velocity(
    val subtype: Long,
    val ifrs: Long,
    val nucv: Long,
    val gs: Long? = null,
    val track: Double? = null,
    val heading: Double? = null,
    val speed: Long? = null,
    val speedType: String? = null,
    val vs: Long? = null,
    val vsSource: String? = null,
    val geoMinusBaro: Long? = null,
  )

  fun velocity(word: String): Velocity {
    val bits = Bits.toBits(word)
    val st = Bits.take(bits, 38, 3)
    val ifrs = Bits.take(bits, 42, 1)
    val nuc = Bits.take(bits, 43, 3)
    var gs: Long? = null
    var track: Double? = null
    var heading: Double? = null
    var speed: Long? = null
    var speedType: String? = null

    if (st == 1L || st == 2L) { // ground speed components
      val f = if (st == 2L) 4 else 1
      val sew = Bits.take(bits, 46, 1)
      val vew = Bits.take(bits, 47, 10)
      val sns = Bits.take(bits, 57, 1)
      val vns = Bits.take(bits, 58, 10)
      val vx = if (sew == 1L) -(vew - 1) * f else (vew - 1) * f
      val vy = if (sns == 1L) -(vns - 1) * f else (vns - 1) * f
      if (vew != 0L || vns != 0L) {
        gs = hypot(vx.toDouble(), vy.toDouble()).toLong()
        track = Math.toDegrees(atan2(vx.toDouble(), vy.toDouble())) % 360.0
        if (track < 0) track += 360.0
        track = round(track * 10) / 10
      }
    } else if (st == 3L || st == 4L) { // heading + airspeed
      val f = if (st == 4L) 4 else 1
      val sh = Bits.take(bits, 46, 1)
      val hdg = Bits.take(bits, 47, 10)
      val t = Bits.take(bits, 57, 1)
      val asRaw = Bits.take(bits, 58, 10)
      if (sh == 1L) heading = round(hdg * 360.0 / 1024 * 10) / 10
      if (asRaw != 0L) {
        speed = f * (asRaw - 1)
        speedType = if (t == 1L) "TAS" else "IAS"
      }
    }

    val vrsrc = Bits.take(bits, 68, 1)
    val svr = Bits.take(bits, 69, 1)
    val vr = Bits.take(bits, 70, 9)
    var vs: Long? = null
    var vsSource: String? = null
    if (vr != 0L) {
      vs = if (svr == 1L) -64 * (vr - 1) else 64 * (vr - 1)
      vsSource = if (vrsrc == 1L) "baro" else "GNSS"
    }

    val sdif = Bits.take(bits, 81, 1)
    val dalt = Bits.take(bits, 82, 7)
    var geoMinusBaro: Long? = null
    if (dalt != 0L && dalt != 127L) {
      geoMinusBaro = (if (sdif == 1L) -1 else 1) * (dalt - 1) * 25
    }

    return Velocity(
      subtype = st,
      ifrs = ifrs,
      nucv = nuc,
      gs = gs,
      track = track,
      heading = heading,
      speed = speed,
      speedType = speedType,
      vs = vs,
      vsSource = vsSource,
      geoMinusBaro = geoMinusBaro,
    )
  }

  // ------------------------------------------------------------- status messages

  /** TC 28 / BDS 6,1 subtype 1: emergency state + Mode A squawk. */
  data class AircraftStatus(
    val subtype: Long,
    val emergency: Long,
    val squawk: String,
  )

  fun aircraftStatus(word: String): AircraftStatus? {
    val bits = Bits.toBits(word)
    val st = Bits.take(bits, 38, 3)
    if (st != 1L) return AircraftStatus(st, 0, "")
    val idcode = Bits.take(bits, 44, 13)
    return AircraftStatus(st, Bits.take(bits, 41, 3), String.format("%04o", idcode))
  }

  /** TC 29 / BDS 6,2: autopilot-selected altitude/heading, QNH, mode flags. */
  data class TargetState(
    val subtype: Long,
    val selAltFt: Long? = null,
    val selAltSource: String? = null,
    val qnhMbar: Double? = null,
    val selHeading: Double? = null,
    val nacp: Long,
    val nicBaro: Long,
    val sil: Long,
    val autopilot: Boolean? = null,
    val vnav: Boolean? = null,
    val altHold: Boolean? = null,
    val approach: Boolean? = null,
    val lnav: Boolean? = null,
    val tcas: Boolean,
  )

  fun targetState(word: String): TargetState {
    val bits = Bits.toBits(word)
    val altRaw = Bits.take(bits, 42, 11)
    val qnhRaw = Bits.take(bits, 53, 9)
    return TargetState(
      subtype = Bits.take(bits, 38, 2),
      selAltFt = if (altRaw != 0L) (altRaw - 1) * 32 else null,
      selAltSource =
        if (altRaw != 0L) {
          if (Bits.take(bits, 41, 1) == 1L) {
            "FMS"
          } else {
            "MCP/FCU"
          }
        } else {
          null
        },
      qnhMbar = if (qnhRaw != 0L) 800 + (qnhRaw - 1) * 0.8 else null,
      selHeading =
        if (Bits.take(bits, 62, 1) == 1L) Bits.take(bits, 63, 9) * 360.0 / 512 else null,
      nacp = Bits.take(bits, 72, 4),
      nicBaro = Bits.take(bits, 76, 1),
      sil = Bits.take(bits, 77, 2),
      autopilot = if (Bits.take(bits, 79, 1) == 1L) Bits.take(bits, 80, 1) == 1L else null,
      vnav = if (Bits.take(bits, 79, 1) == 1L) Bits.take(bits, 81, 1) == 1L else null,
      altHold = if (Bits.take(bits, 79, 1) == 1L) Bits.take(bits, 82, 1) == 1L else null,
      approach = if (Bits.take(bits, 79, 1) == 1L) Bits.take(bits, 84, 1) == 1L else null,
      lnav = if (Bits.take(bits, 79, 1) == 1L) Bits.take(bits, 86, 1) == 1L else null,
      tcas = Bits.take(bits, 85, 1) == 1L,
    )
  }

  /** TC 31 / BDS 6,5: ADS-B version, SIL, NACp, NIC baro. */
  data class OpStatus(
    val subtype: Long,
    val cc: Long,
    val om: Long,
    val version: Long,
    val naca: Long,
    val nacp: Long,
    val sil: Long,
    val hrd: Long,
    val nicBaro: Long? = null,
  )

  fun operationalStatus(word: String): OpStatus {
    val bits = Bits.toBits(word)
    val subtype = Bits.take(bits, 38, 3)
    val version = Bits.take(bits, 73, 3)
    return OpStatus(
      subtype = subtype,
      cc = Bits.take(bits, 41, 16),
      om = Bits.take(bits, 57, 16),
      version = version,
      naca = Bits.take(bits, 76, 1),
      nacp = Bits.take(bits, 77, 4),
      sil = Bits.take(bits, 83, 2),
      hrd = Bits.take(bits, 86, 1),
      nicBaro = if (subtype == 0L && version >= 1) Bits.take(bits, 85, 1) else null,
    )
  }

  // ------------------------------------------------------------- frame dispatch

  data class Frame(
    val icao: String,
    val typeCode: Long,
    val callsign: String? = null,
    val altitudeFt: Long? = null,
    val altitudeM: Long? = null,
    val velocity: Velocity? = null,
    val status: AircraftStatus? = null,
    val target: TargetState? = null,
    val op: OpStatus? = null,
    val cpr: Cpr? = null,
  )

  /** Decode one 28-hex-character DF17 word, or null when it is not a DF17 frame. */
  fun decode(word: String): Frame? {
    if (word.length != 28) return null
    val first = word.substring(0, 2).toIntOrNull(16) ?: return null
    if (first !in 0x88..0x8F) return null
    val bits = Bits.toBits(word)
    val tc = Bits.take(bits, 33, 5)
    val icao = word.substring(2, 8).uppercase()

    var callsign: String? = null
    var altitudeFt: Long? = null
    var altitudeM: Long? = null
    var velocity: Velocity? = null
    var status: AircraftStatus? = null
    var target: TargetState? = null
    var op: OpStatus? = null
    var cpr: Cpr? = null

    when (tc) {
      1L, 2L, 3L, 4L -> {
        callsign = callsign(word).text.ifBlank { null }
      }

      // Reserved type code, but the captured frames carry a BDS 0,5-shaped baro
      // altitude with zeroed CPR: an "altitude only" report.
      0L -> {
        altitudeFt = altitudeBaro(word)
        cpr = cprFields(word)
      }

      9L, 10L, 11L, 12L, 13L, 14L, 15L, 16L, 17L, 18L -> {
        altitudeFt = altitudeBaro(word)
        cpr = cprFields(word)
      }

      19L -> {
        velocity = velocity(word)
      }

      20L, 21L, 22L -> {
        altitudeM = altitudeGnssMeters(word)
        cpr = cprFields(word)
      }

      28L -> {
        status = aircraftStatus(word)
      }

      29L -> {
        target = targetState(word)
      }

      31L -> {
        op = operationalStatus(word)
      }
    }

    return Frame(
      icao = icao,
      typeCode = tc,
      callsign = callsign,
      altitudeFt = altitudeFt,
      altitudeM = altitudeM,
      velocity = velocity,
      status = status,
      target = target,
      op = op,
      cpr = cpr,
    )
  }
}
