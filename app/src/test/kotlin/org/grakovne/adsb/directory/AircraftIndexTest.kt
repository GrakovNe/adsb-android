package org.grakovne.adsb.directory

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AircraftIndexTest {
  // Raw strings keep \N and the embedded quotes literal; the trailing active
  // flag is left unquoted so no line ends in a quote before the closing triple.
  private fun index(vararg lines: String): AircraftIndex = AircraftIndex.parse(lines.asSequence())

  @Test
  fun `resolves an IATA prefix to airline and country`() {
    val idx = index("""130,"Aeroflot Russian Airlines",\N,"SU","AFL","AEROFLOT","Russia",Y""")
    val info = idx.airlineFor("SU1234")
    assertEquals("Aeroflot Russian Airlines", info?.name)
    assertEquals("Russia", info?.country)
  }

  @Test
  fun `resolves an ICAO prefix`() {
    val idx = index("""130,"Aeroflot Russian Airlines",\N,"SU","AFL","AEROFLOT","Russia",Y""")
    assertEquals("Aeroflot Russian Airlines", idx.airlineFor("AFL100")?.name)
  }

  @Test
  fun `callsign lookup is case-insensitive`() {
    val idx = index("""130,"Aeroflot Russian Airlines",\N,"SU","AFL","AEROFLOT","Russia",Y""")
    assertEquals("Aeroflot Russian Airlines", idx.airlineFor("su1234")?.name)
  }

  @Test
  fun `registration-style and empty callsigns resolve to nothing`() {
    val idx = index("""130,"Aeroflot Russian Airlines",\N,"SU","AFL","AEROFLOT","Russia",Y""")
    assertNull(idx.airlineFor("N123AB"))
    assertNull(idx.airlineFor(null))
    assertNull(idx.airlineFor(""))
    assertNull(idx.airlineFor("   "))
  }

  @Test
  fun `quoted names with commas and escaped quotes survive parsing`() {
    val idx = index("""10,"Hello, ""World"" Air",\N,"HW","HLW","HELLO","Testland",Y""")
    val info = idx.airlineFor("HW1")
    assertEquals("Hello, \"World\" Air", info?.name)
    assertEquals("Testland", info?.country)
  }

  @Test
  fun `missing markers register no code`() {
    val idx = index("""7,"Ghost Air",\N,"-","\N","\N","\N",Y""")
    assertNull(idx.airlineFor("GH1"))
    assertNull(idx.airlineFor("X"))
  }

  @Test
  fun `an active row wins a shared code over an inactive one`() {
    val idx =
      index(
        """1,"Old Air",\N,"OA","OLA","OLD","Xland",N""",
        """2,"New Air",\N,"OA","NWE","NEW","Yland",Y""",
      )
    assertEquals("New Air", idx.airlineFor("OA1")?.name)
  }

  @Test
  fun `without an active row the first occurrence keeps the code`() {
    val idx =
      index(
        """1,"First Air",\N,"FA","FAI","FIRST","A",N""",
        """2,"Second Air",\N,"FA","SEC","SECOND","B",N""",
      )
    assertEquals("First Air", idx.airlineFor("FA1")?.name)
  }

  @Test
  fun `a header line is skipped`() {
    val idx =
      index(
        "AirlineID,Name",
        """130,"Aeroflot Russian Airlines",\N,"SU","AFL","AEROFLOT","Russia",Y""",
      )
    assertEquals("Aeroflot Russian Airlines", idx.airlineFor("SU1")?.name)
  }
}
