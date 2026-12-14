package org.grakovne.adsb.adsb

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/**
 * The worked examples from Junzi Sun's "The 1090 Megahertz Riddle" — the same ones
 * the Python reference decoder (decode_adsb.py) proves itself against. If any of
 * these drift, the bit layouts are wrong and no output can be trusted.
 */
class Df17BookExamplesTest {
  @Test
  fun `callsign example decodes to KLM1023`() {
    val cs = Df17.callsign("8D4840D6202CC371C32CE0576098")
    assertEquals(4L, cs.typeCode)
    assertEquals(0L, cs.ca)
    assertEquals("KLM1023", cs.text)
  }

  @Test
  fun `baro altitude example decodes to 38000 ft`() {
    assertEquals(38000L, Df17.altitudeBaro("8D40621D58C382D690C8AC2863A7"))
  }

  @Test
  fun `cpr pair resolves to the book position near Amsterdam`() {
    val pos =
      Df17.globalPosition(
        "8D40621D58C382D690C8AC2863A7",
        "8D40621D58C386435CC412692AD6",
      )
    assertNotNull(pos)
    assertEquals(52.2572, pos!!.latEven, 0.0001)
    assertEquals(3.9194, pos.lonEven, 0.0001)
  }

  @Test
  fun `velocity example A is ground speed with a descent`() {
    val v = Df17.velocity("8D485020994409940838175B284F")
    assertEquals(159L, v.gs)
    assertEquals(182.88, v.track!!, 0.05)
    assertEquals(-832L, v.vs)
  }

  @Test
  fun `velocity example B is true airspeed with heading`() {
    val v = Df17.velocity("8DA05F219B06B6AF189400CBC33F")
    assertEquals(375L, v.speed)
    assertEquals("TAS", v.speedType)
    assertEquals(243.98, v.heading!!, 0.05)
    assertEquals(-2304L, v.vs)
  }

  @Test
  fun `full frame dispatch keeps icao and type code`() {
    val frame = Df17.decode("8D4840D6202CC371C32CE0576098")
    assertNotNull(frame)
    assertEquals("4840D6", frame!!.icao)
    assertEquals(4L, frame.typeCode)
    assertEquals("KLM1023", frame.callsign)
  }

  @Test
  fun `non DF17 words are rejected`() {
    // DF 10 (surveillance reply), not DF 17: first byte outside 0x88..0x8F.
    assertEquals(null, Df17.decode("5A00000000000000000000000000"))
    assertEquals(null, Df17.decode("too short"))
  }
}
