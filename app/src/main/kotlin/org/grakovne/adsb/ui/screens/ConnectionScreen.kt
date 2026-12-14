package org.grakovne.adsb.ui.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.common.LocalNetworkAccess
import org.grakovne.adsb.ui.components.ConnectionChip
import org.grakovne.adsb.viewmodel.ConnectionViewModel

/** Receiver address, port, auto-connect and the live connection state. */
@Composable
fun ConnectionScreen(viewModel: ConnectionViewModel) {
  val savedHost by viewModel.savedHost.collectAsState()
  val savedPort by viewModel.savedPort.collectAsState()
  val autoConnect by viewModel.autoConnect.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()
  val context = LocalContext.current

  var host by remember(savedHost) { mutableStateOf(savedHost) }
  var port by remember(savedPort) { mutableStateOf(savedPort.toString()) }

  val portInt = port.toIntOrNull()
  val canConnect = host.isNotBlank() && portInt != null && portInt in 1..65535
  val isConnected = connectionState is ConnectionState.Connected
  val lanPermissionGranted = LocalNetworkAccess.isGranted(context)

  // On Android 17+ the socket stays blocked until ACCESS_LOCAL_NETWORK is granted,
  // so the connect button asks for it first and retries the connect after.
  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted && canConnect) viewModel.connect(host, portInt!!)
    }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.connection_title),
        style = MaterialTheme.typography.headlineSmall,
      )
      ConnectionChip(connectionState)
    }

    OutlinedTextField(
      value = host,
      onValueChange = { host = it },
      label = { Text(stringResource(R.string.connection_host)) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
      value = port,
      onValueChange = { input -> port = input.filter { it.isDigit() }.take(5) },
      label = { Text(stringResource(R.string.connection_port)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.fillMaxWidth(),
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(stringResource(R.string.connection_auto), style = MaterialTheme.typography.bodyLarge)
      Switch(checked = autoConnect, onCheckedChange = viewModel::setAutoConnect)
    }

    HorizontalDivider()

    if (isConnected) {
      Button(
        onClick = viewModel::disconnect,
        modifier = Modifier.fillMaxWidth(),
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
            permissionLauncher.launch(LocalNetworkAccess.permission)
          }
        },
        enabled = canConnect,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(stringResource(R.string.connection_connect))
      }
    }

    if (!lanPermissionGranted) {
      Text(
        text = stringResource(R.string.connection_permission_needed),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }

    Text(
      text = stringResource(R.string.connection_hint),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (connectionState is ConnectionState.Failed) {
      Text(
        text = stringResource(R.string.status_failed, (connectionState as ConnectionState.Failed).message),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}
