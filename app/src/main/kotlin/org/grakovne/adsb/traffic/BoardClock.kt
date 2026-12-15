package org.grakovne.adsb.traffic

import javax.inject.Inject
import javax.inject.Singleton

/**
 * The receiver has no wall clock — every timestamp it prints is monotonic since
 * boot. This anchors those stamps to the phone clock so history can be displayed
 * as time of day: each anchored pair (boardNow, wallNow) lets any record's board
 * capture time be converted with `wallNow - (boardNow - captureMs)`.
 *
 * Without an anchor yet, [wallFor] returns null and callers store 0 ("unknown"),
 * never a fabricated timestamp.
 */
@Singleton
class BoardClock
  @Inject
  constructor() {
    @Volatile private var lastBoardNowMs: Long? = null

    @Volatile private var lastWallMs: Long? = null

    /** Records a fresh (board time, phone time) pair. Older observations never overwrite. */
    fun note(
      boardNowMs: Long,
      wallMs: Long,
    ) {
      val previous = lastBoardNowMs
      if (previous != null && boardNowMs < previous) return
      lastBoardNowMs = boardNowMs
      lastWallMs = wallMs
    }

    /**
     * A new boot id means the monotonic epoch restarted near zero: the old anchor
     * would convert every new capture to a negative wall time, so it is dropped.
     */
    fun resetForBoot() {
      lastBoardNowMs = null
      lastWallMs = null
    }

    /** Phone-clock estimate for a board capture time, or null before the first anchor. */
    fun wallFor(boardMs: Long?): Long? {
      val boardNow = lastBoardNowMs ?: return null
      val wall = lastWallMs ?: return null
      val capture = boardMs ?: return null
      return wall - (boardNow - capture)
    }

    val isAnchored: Boolean
      get() = lastBoardNowMs != null
  }
