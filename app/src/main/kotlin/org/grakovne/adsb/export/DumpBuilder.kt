package org.grakovne.adsb.export

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.grakovne.adsb.persistence.entity.FrameEntity
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity

/** The on-disk shape of an exported dump. Version 1; bump [formatVersion] with care. */
@Serializable
data class DumpDocument(
  val format: String = "pocket-adsb-dump",
  val formatVersion: Int = 1,
  val appVersion: String,
  val exportedAtMs: Long,
  val receiver: ReceiverMeta? = null,
  val session: SessionMeta,
  val aircraft: List<DumpAircraft>,
  val watchlist: List<DumpSubscription> = emptyList(),
)

@Serializable
data class ReceiverMeta(
  val host: String? = null,
  val port: Int? = null,
  val bootId: String? = null,
  val status: Map<String, String>? = null,
)

@Serializable
data class SessionMeta(
  val packets: Int,
  val noise: Int,
  @SerialName("lastDumpAtMs") val lastDumpAtMs: Long? = null,
)

@Serializable
data class DumpAircraft(
  val icao: String,
  val callsign: String? = null,
  val firstSeenMs: Long,
  val lastSeenMs: Long,
  val lastSeenWallMs: Long,
  val frameCount: Int,
  val uniqueWords: Int,
  val latest: DumpLatest,
  val frames: List<DumpFrame>,
  val positions: List<DumpPosition>,
  val watched: Boolean = false,
)

@Serializable
data class DumpLatest(
  val altitudeFt: Long? = null,
  val gsKt: Long? = null,
  val vsFpm: Long? = null,
  val trackDeg: Double? = null,
  val headingDeg: Double? = null,
  val airspeedKt: Long? = null,
  val speedType: String? = null,
  val squawk: String? = null,
  val qnhMbar: Double? = null,
  val apAltitudeFt: Long? = null,
  val position: DumpPosition? = null,
)

@Serializable
data class DumpFrame(
  val capturedMs: Long,
  val wallMs: Long,
  val typeCode: Long,
  val word: String,
  val summary: String,
  val altitudeFt: Long? = null,
)

@Serializable
data class DumpPosition(
  val capturedMs: Long,
  val wallMs: Long,
  val lat: Double,
  val lon: Double,
)

@Serializable
data class DumpSubscription(
  val icao: String,
  val callsign: String? = null,
  val addedAtWallMs: Long,
)

/** Raw material the builder turns into a [DumpDocument]. */
data class DumpInput(
  val appVersion: String,
  val exportedAtMs: Long,
  val sessionPackets: Int,
  val sessionNoise: Int,
  val lastDumpAtMs: Long?,
  val receiverHost: String?,
  val receiverPort: Int?,
  val receiverBootId: String?,
  val receiverStatus: Map<String, String>?,
  val aircraft: List<AircraftEntity>,
  val frames: List<FrameEntity>,
  val positions: List<PositionEntity>,
  val subscriptions: List<SubscriptionEntity>,
  val watchedIcaos: Set<String>,
)

/** Pure JSON assembly: no Android, no IO — unit-tested against re-parsing. */
object DumpBuilder {
  private val json =
    Json {
      prettyPrint = true
      encodeDefaults = true
    }

  fun build(input: DumpInput): String = json.encodeToString(document(input))

  fun document(input: DumpInput): DumpDocument =
    DumpDocument(
      appVersion = input.appVersion,
      exportedAtMs = input.exportedAtMs,
      receiver =
        ReceiverMeta(
          host = input.receiverHost,
          port = input.receiverPort,
          bootId = input.receiverBootId,
          status = input.receiverStatus,
        ),
      session =
        SessionMeta(
          packets = input.sessionPackets,
          noise = input.sessionNoise,
          lastDumpAtMs = input.lastDumpAtMs,
        ),
      aircraft =
        input.aircraft.map { row ->
          val frames = input.frames.filter { it.icao == row.icao }
          val positions = input.positions.filter { it.icao == row.icao }
          DumpAircraft(
            icao = row.icao,
            callsign = row.callsign,
            firstSeenMs = row.firstSeenMs,
            lastSeenMs = row.lastSeenMs,
            lastSeenWallMs = row.lastSeenWallMs,
            frameCount = row.frameCount,
            uniqueWords = row.uniqueWords,
            latest =
              DumpLatest(
                altitudeFt = row.altitudeFt,
                gsKt = row.gsKt,
                vsFpm = row.vsFpm,
                trackDeg = row.trackDeg,
                headingDeg = row.headingDeg,
                airspeedKt = row.airspeedKt,
                speedType = row.speedType,
                squawk = row.squawk,
                qnhMbar = row.qnhMbar,
                apAltitudeFt = row.apAltitudeFt,
                position =
                  row.lat
                    ?.let { lat ->
                      row.lon?.let { lon ->
                        DumpPosition(row.posCapturedMs ?: row.lastSeenMs, row.lastSeenWallMs, lat, lon)
                      }
                    },
              ),
            frames =
              frames.map { frame ->
                DumpFrame(frame.capturedMs, frame.wallMs, frame.typeCode, frame.word, frame.summary, frame.altitudeFt)
              },
            positions =
              positions.map { pos ->
                DumpPosition(pos.capturedMs, pos.wallMs, pos.lat, pos.lon)
              },
            watched = row.icao in input.watchedIcaos,
          )
        },
      watchlist =
        input.subscriptions.map { sub ->
          DumpSubscription(sub.icao, sub.callsign, sub.addedAtWallMs)
        },
    )

  /** One aircraft's slice, for the share sheet. */
  fun buildAircraft(
    input: DumpInput,
    icao: String,
  ): String? {
    val row = input.aircraft.firstOrNull { it.icao == icao.uppercase() } ?: return null
    val single = input.copy(aircraft = listOf(row))
    return json.encodeToString(document(single))
  }
}
