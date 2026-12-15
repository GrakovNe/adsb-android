package org.grakovne.adsb.acceptancetest

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiAutomatorTestScope
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.uiAutomator
import androidx.test.uiautomator.watcher.PermissionDialog

const val TARGET_PACKAGE = "org.grakovne.adsb.minified"
const val DEFAULT_TIMEOUT_MS = 45_000L
const val SHORT_TIMEOUT_MS = 8_000L

/** Compose testTags surface as the accessibility node's view id (raw tag) once
 * testTagsAsResourceId is enabled at the root; tolerate a package prefix too. */
private fun AccessibilityNodeInfo.hasTag(tag: String): Boolean =
  viewIdResourceName == tag || viewIdResourceName?.endsWith("/$tag") == true

fun UiAutomatorTestScope.tag(
  tag: String,
  timeoutMs: Long = DEFAULT_TIMEOUT_MS,
): UiObject2 = onElement(timeoutMs) { hasTag(tag) }

fun UiAutomatorTestScope.tagOrNull(
  tag: String,
  timeoutMs: Long = SHORT_TIMEOUT_MS,
): UiObject2? = onElementOrNull(timeoutMs) { hasTag(tag) }

fun UiAutomatorTestScope.text(
  value: String,
  timeoutMs: Long = DEFAULT_TIMEOUT_MS,
): UiObject2 = onElement(timeoutMs) { this.text?.toString() == value }

/**
 * A [UiObject2] is a snapshot of one accessibility node; Compose replaces nodes on
 * recomposition, so anything done to an object found a moment ago can hit a node that
 * no longer exists. Interactions look the element up again and retry while the node
 * keeps changing under it.
 */
fun <T> UiAutomatorTestScope.onFreshTag(
  tag: String,
  timeoutMs: Long = DEFAULT_TIMEOUT_MS,
  action: (UiObject2) -> T,
): T {
  val deadline = System.currentTimeMillis() + timeoutMs
  var stale: StaleObjectException? = null
  while (System.currentTimeMillis() < deadline) {
    val element = tagOrNull(tag, timeoutMs = 1_000)
    if (element == null) continue
    try {
      return action(element)
    } catch (ex: StaleObjectException) {
      stale = ex
      Thread.sleep(200)
    }
  }
  throw AssertionError(
    when (stale) {
      null -> "No element with tag $tag within ${timeoutMs}ms"
      else -> "Element with tag $tag kept changing for ${timeoutMs}ms"
    },
    stale,
  )
}

fun UiAutomatorTestScope.clickTag(tag: String) = onFreshTag(tag) { it.click() }

/** The whole acceptance flow: fake receiver up, app data cleared, app on screen. */
fun withAdsbApp(block: UiAutomatorTestScope.(FakeReceiver) -> Unit) {
  uiAutomator {
    // A wedged ANR dialog from a previous test would cover the app window.
    device.executeShellCommand("settings put global hide_error_dialogs 1")
    clearTargetApp()
    device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.ACCESS_LOCAL_NETWORK")
    device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS")

    val receiver = FakeReceiver()
    receiver.start()
    try {
      watchFor(PermissionDialog) { clickAllow() }
      startApp(TARGET_PACKAGE)
      waitForAppToBeVisible(TARGET_PACKAGE)
      tag("trafficScreen")
      block(receiver)
    } finally {
      receiver.close()
      device.executeShellCommand("am force-stop $TARGET_PACKAGE")
    }
  }
}

// The uiautomator shell server occasionally fails on a busy emulator; retry once.
private fun UiAutomatorTestScope.clearTargetApp() {
  repeat(2) {
    try {
      androidx.test.shell.Shell.application.clearAppData(TARGET_PACKAGE)
      return
    } catch (_: IllegalStateException) {
      Thread.sleep(2_000)
    }
  }
  androidx.test.shell.Shell.application.clearAppData(TARGET_PACKAGE)
}

fun UiAutomatorTestScope.openTab(label: String) = text(label).click()