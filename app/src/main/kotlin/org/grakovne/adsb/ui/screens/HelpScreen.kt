package org.grakovne.adsb.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R

/**
 * The in-app reference: what the DF17 type codes mean, the aviation terms the UI
 * uses, what the receiver counters measure, and where the bundled data comes
 * from. Purely presentational; nothing here depends on live state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.help_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.back),
            )
          }
        },
      )
    },
    modifier = Modifier.fillMaxSize().testTag("helpScreen"),
  ) { padding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.help_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
      )

      Section(stringResource(R.string.help_section_types))
      typeGlossary().forEach { (term, desc) -> GlossaryRow(term, desc) }

      HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
      Section(stringResource(R.string.help_section_terms))
      termGlossary().forEach { (term, desc) -> GlossaryRow(term, desc) }

      HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
      Section(stringResource(R.string.help_section_counters))
      counterGlossary().forEach { (term, desc) -> GlossaryRow(term, desc) }

      HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
      Section(stringResource(R.string.help_section_data))
      Text(
        text = stringResource(R.string.help_data_offline),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.help_data_licenses),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 32.dp),
      )
    }
  }
}

@Composable
private fun Section(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 4.dp),
  )
}

@Composable
private fun GlossaryRow(
  term: String,
  desc: String,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(text = term, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    Text(
      text = desc,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun typeGlossary(): List<Pair<String, String>> =
  listOf(
    R.string.df17_type_altitude to R.string.df17_help_altitude,
    R.string.df17_type_identification to R.string.df17_help_identification,
    R.string.df17_type_position to R.string.df17_help_position,
    R.string.df17_type_velocity to R.string.df17_help_velocity,
    R.string.df17_type_position_gnss to R.string.df17_help_position_gnss,
    R.string.df17_type_status to R.string.df17_help_status,
    R.string.df17_type_target to R.string.df17_help_target,
    R.string.df17_type_op to R.string.df17_help_op,
    R.string.df17_type_other to R.string.df17_help_other,
  ).map { (term, desc) -> stringResource(term) to stringResource(desc) }

@Composable
private fun termGlossary(): List<Pair<String, String>> =
  listOf(
    R.string.help_term_adsb to R.string.help_desc_adsb,
    R.string.help_term_icao24 to R.string.help_desc_icao24,
    R.string.help_term_df17 to R.string.help_desc_df17,
    R.string.help_term_callsign to R.string.help_desc_callsign,
    R.string.help_term_codes to R.string.help_desc_codes,
    R.string.help_term_squawk to R.string.help_desc_squawk,
    R.string.help_term_qnh to R.string.help_desc_qnh,
    R.string.help_term_nacp to R.string.help_desc_nacp,
    R.string.help_term_cpr to R.string.help_desc_cpr,
  ).map { (term, desc) -> stringResource(term) to stringResource(desc) }

@Composable
private fun counterGlossary(): List<Pair<String, String>> =
  listOf(
    R.string.help_counter_bursts to R.string.help_desc_counter_bursts,
    R.string.help_counter_polls to R.string.help_desc_counter_polls,
    R.string.help_counter_queue_peak to R.string.help_desc_counter_queue_peak,
    R.string.help_counter_queue_full to R.string.help_desc_counter_queue_full,
    R.string.help_counter_filtered to R.string.help_desc_counter_filtered,
    R.string.help_counter_deferred to R.string.help_desc_counter_deferred,
    R.string.help_counter_retries to R.string.help_desc_counter_retries,
    R.string.help_counter_rearm to R.string.help_desc_counter_rearm,
    R.string.help_counter_ram to R.string.help_desc_counter_ram,
  ).map { (term, desc) -> stringResource(term) to stringResource(desc) }
