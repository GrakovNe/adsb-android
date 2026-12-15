package org.grakovne.adsb.ui.screens

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.grakovne.adsb.BuildConfig
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.common.ColorScheme
import org.grakovne.adsb.common.LocalNetworkAccess
import org.grakovne.adsb.common.UnitSystem
import org.grakovne.adsb.ui.components.ConnectionChip
import org.grakovne.adsb.viewmodel.SettingsViewModel

/** Receiver, notifications, appearance and data — everything the user configures. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val savedHost by viewModel.savedHost.collectAsState()
  val savedPort by viewModel.savedPort.collectAsState()
  val autoConnect by viewModel.autoConnect.collectAsState()
  val backgroundConnection by viewModel.backgroundConnection.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()
  val watchNotifications by viewModel.watchNotifications.collectAsState()
  val notifyOnDetection by viewModel.notifyOnDetection.collectAsState()
  val notifyOnAltitude by viewModel.notifyOnAltitudeChange.collectAsState()
  val colorScheme by viewModel.colorScheme.collectAsState()
  val unitSystem by viewModel.unitSystem.collectAsState()
  val materialYou by viewModel.materialYou.collectAsState()
  val watchlist by viewModel.watchlist.collectAsState()

  var host by remember(savedHost) { mutableStateOf(savedHost) }
  var port by remember(savedPort) { mutableStateOf(savedPort.toString()) }
  var showClearDialog by remember { mutableStateOf(false) }

  val portInt = port.toIntOrNull()
  val canConnect = host.isNotBlank() && portInt != null && portInt in 1..65535
  val isConnected = connectionState is ConnectionState.Connected
  val lanGranted = LocalNetworkAccess.isGranted(context)

  val lanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted && canConnect) viewModel.connect(host, portInt!!)
    }
  val notificationsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        // The dump reads every table; the IO work stays off the main thread,
        // the Toast needs its Looper and shows from Main.
        val result =
          withContext(Dispatchers.IO) {
            runCatching {
              val json = viewModel.buildDumpJson()
              context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: error("cannot open the destination")
            }
          }
        val message =
          result.fold(
            onSuccess = { context.getString(R.string.data_export_done) },
            onFailure = { context.getString(R.string.data_export_failed, it.message ?: "?") },
          )
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
      }
    }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("settingsScreen"),
  ) {
    Text(
      text = stringResource(R.string.settings_title),
      style = MaterialTheme.typography.headlineSmall,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )

    // ------------------------------------------------------------- receiver
    SectionHeader(stringResource(R.string.settings_receiver))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedTextField(
        value = host,
        onValueChange = { host = it },
        label = { Text(stringResource(R.string.connection_host)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("hostField"),
      )
      OutlinedTextField(
        value = port,
        onValueChange = { input -> port = input.filter { it.isDigit() }.take(5) },
        label = { Text(stringResource(R.string.connection_port)) },
        singleLine = true,
        isError = port.isNotEmpty() && !canConnect,
        supportingText =
          if (port.isNotEmpty() && !canConnect) {
            { Text(stringResource(R.string.connection_invalid_port)) }
          } else {
            null
          },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().testTag("portField"),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(stringResource(R.string.connection_auto), style = MaterialTheme.typography.bodyLarge)
        Switch(
          checked = autoConnect,
          onCheckedChange = viewModel::setAutoConnect,
          modifier = Modifier.testTag("autoConnectSwitch"),
        )
      }
      SwitchRow(
        label = stringResource(R.string.connection_background),
        checked = backgroundConnection,
        onCheckedChange = viewModel::setBackgroundConnection,
        testTag = "backgroundConnectionSwitch",
      )
      Text(
        text = stringResource(R.string.connection_background_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (isConnected) {
        Button(
          onClick = viewModel::disconnect,
          modifier = Modifier.fillMaxWidth().testTag("disconnectButton"),
        ) {
          Text(stringResource(R.string.connection_disconnect))
        }
      } else {
        Button(
          onClick = {
            if (!canConnect) return@Button
            if (LocalNetworkAccess.isGranted(context)) {
              viewModel.connect(host, portInt!!)
            } else {
              lanLauncher.launch(LocalNetworkAccess.permission)
            }
          },
          enabled = canConnect,
          modifier = Modifier.fillMaxWidth().testTag("connectButton"),
        ) {
          Text(stringResource(R.string.connection_connect))
        }
      }
      if (!lanGranted) {
        Text(
          text = stringResource(R.string.connection_permission_needed),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
        OutlinedButton(onClick = { lanLauncher.launch(LocalNetworkAccess.permission) }) {
          Text(stringResource(R.string.connection_permission_button))
        }
      }
      Text(
        text = stringResource(R.string.connection_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (connectionState is ConnectionState.Failed) {
        Text(
          text =
            stringResource(
              R.string.status_failed,
              (connectionState as ConnectionState.Failed).message,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

    // ------------------------------------------------------------- notifications
    SectionHeader(stringResource(R.string.settings_notifications))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SwitchRow(
        label = stringResource(R.string.notify_master),
        checked = watchNotifications,
        onCheckedChange = viewModel::setWatchNotifications,
        testTag = "notifyMaster",
      )
      SwitchRow(
        label = stringResource(R.string.notify_detection),
        checked = notifyOnDetection,
        enabled = watchNotifications,
        onCheckedChange = viewModel::setNotifyOnDetection,
        testTag = "notifyDetection",
      )
      SwitchRow(
        label = stringResource(R.string.notify_altitude),
        checked = notifyOnAltitude,
        enabled = watchNotifications,
        onCheckedChange = viewModel::setNotifyOnAltitudeChange,
        testTag = "notifyAltitude",
      )
      if (watchNotifications && !notificationsPermissionGranted(context)) {
        Text(
          text = stringResource(R.string.notify_permission_needed),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
        OutlinedButton(
          onClick = {
            notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          },
        ) {
          Text(stringResource(R.string.notify_permission_button))
        }
      }
      if (watchlist.isNotEmpty()) {
        Text(
          text = stringResource(R.string.notify_channel_watched_name),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        watchlist.forEach { sub ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = sub.callsign?.let { "$it · ${sub.icao}" } ?: sub.icao,
              style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(
              onClick = { viewModel.unwatch(sub.icao) },
              modifier = Modifier.testTag("unwatch_${sub.icao}"),
            ) {
              Text(stringResource(R.string.traffic_watch_remove, sub.callsign ?: sub.icao))
            }
          }
        }
      } else {
        Text(
          text = stringResource(R.string.notify_watchlist_empty),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

    // ------------------------------------------------------------- appearance
    SectionHeader(stringResource(R.string.settings_appearance))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(stringResource(R.string.appearance_theme), style = MaterialTheme.typography.bodyLarge)
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        val options =
          listOf(
            ColorScheme.FOLLOW_SYSTEM to stringResource(R.string.appearance_system),
            ColorScheme.LIGHT to stringResource(R.string.appearance_light),
            ColorScheme.DARK to stringResource(R.string.appearance_dark),
            ColorScheme.BLACK to stringResource(R.string.appearance_black),
          )
        options.forEachIndexed { index, (scheme, label) ->
          SegmentedButton(
            selected = colorScheme == scheme,
            onClick = { viewModel.setColorScheme(scheme) },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            modifier = Modifier.testTag("theme_${scheme.name}"),
          ) {
            Text(label)
          }
        }
      }
      SwitchRow(
        label = stringResource(R.string.appearance_material_you),
        checked = materialYou,
        onCheckedChange = viewModel::setMaterialYou,
        testTag = "materialYou",
      )
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

    // ------------------------------------------------------------- measurements
    SectionHeader(stringResource(R.string.settings_units))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(stringResource(R.string.units_system), style = MaterialTheme.typography.bodyLarge)
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        val options =
          listOf(
            UnitSystem.IMPERIAL to stringResource(R.string.units_imperial),
            UnitSystem.METRIC to stringResource(R.string.units_metric),
          )
        options.forEachIndexed { index, (system, label) ->
          SegmentedButton(
            selected = unitSystem == system,
            onClick = { viewModel.setUnitSystem(system) },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            modifier = Modifier.testTag("units_${system.name}"),
          ) {
            Text(label)
          }
        }
      }
      Text(
        text = stringResource(R.string.units_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

    // ------------------------------------------------------------- data
    SectionHeader(stringResource(R.string.settings_data))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.data_export),
        style = MaterialTheme.typography.bodyLarge,
      )
      Text(
        text = stringResource(R.string.data_export_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = { exportLauncher.launch("pocket-adsb-dump.json") },
        modifier = Modifier.testTag("exportButton"),
      ) {
        Text(stringResource(R.string.data_export))
      }
      Text(
        text = stringResource(R.string.data_clear_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = { showClearDialog = true },
        modifier = Modifier.testTag("clearButton"),
      ) {
        Text(stringResource(R.string.data_clear))
      }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

    // ------------------------------------------------------------- about
    SectionHeader(stringResource(R.string.settings_about))
    Column(
      modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = "${stringResource(R.string.about_version)}: ${BuildConfig.VERSION_NAME}",
        style = MaterialTheme.typography.bodyMedium,
      )
      Text(
        text = stringResource(R.string.about_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.about_licenses),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  if (showClearDialog) {
    AlertDialog(
      onDismissRequest = { showClearDialog = false },
      title = { Text(stringResource(R.string.data_clear_confirm_title)) },
      text = { Text(stringResource(R.string.data_clear_hint)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearDialog = false
            scope.launch {
              withContext(Dispatchers.IO) { viewModel.clearTraffic() }
              Toast.makeText(context, context.getString(R.string.data_cleared), Toast.LENGTH_SHORT).show()
            }
          },
          modifier = Modifier.testTag("clearConfirm"),
        ) {
          Text(stringResource(R.string.data_clear_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearDialog = false }) {
          Text(stringResource(R.string.data_clear_cancel))
        }
      },
    )
  }
}

@Composable
private fun SectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
  )
}

@Composable
private fun SwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
  enabled: Boolean = true,
) {
  Row(
    modifier = Modifier.fillMaxWidth().testTag(testTag),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color =
        if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
  }
}

private fun notificationsPermissionGranted(context: android.content.Context): Boolean =
  android.os.Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
    android.content.pm.PackageManager.PERMISSION_GRANTED
