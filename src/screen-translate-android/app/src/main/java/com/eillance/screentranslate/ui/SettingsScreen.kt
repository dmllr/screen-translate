package com.eillance.screentranslate.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.eillance.screentranslate.BuildConfig
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.eillance.screentranslate.app
import com.eillance.screentranslate.assist.AssistantService
import com.eillance.screentranslate.models.PackState
import com.eillance.screentranslate.models.StaticCatalog
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(contentPadding: PaddingValues, onOpenLicenses: () -> Unit, modifier: Modifier = Modifier) {
  val app = LocalContext.current.app
  val s by app.settings.state.collectAsState()
  val states by app.models.states.collectAsState()

  Column(
    modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(contentPadding)
      .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    SectionCard("Text detector") {
      StaticCatalog.detectors.forEach { pack ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          RadioButton(
            selected = s.detectorPackId == pack.id,
            onClick = { app.settings.update { it.copy(detectorPackId = pack.id) } },
            enabled = states[pack.id] is PackState.Installed,
          )
          Column {
            Text(pack.title)
            Text(pack.description, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
      LabeledSlider(
        "Detection resolution: ${s.detectorMaxSide}px",
        "Higher finds smaller text but is slower.",
        s.detectorMaxSide.toFloat(), 640f..2048f, steps = 11,
      ) { v -> app.settings.update { it.copy(detectorMaxSide = (v / 128).roundToInt() * 128) } }
    }

    SectionCard("Translation") {
      LabeledSlider(
        "Translation threads: ${s.translationThreads}",
        "More threads translate long screens faster but use more memory.",
        s.translationThreads.toFloat(), 1f..4f, steps = 2,
      ) { v -> app.settings.update { it.copy(translationThreads = v.roundToInt()) } }
    }

    SectionCard("Continuous mode") {
      LabeledSlider(
        "Check every ${s.continuousIntervalMs} ms",
        "How often the screen is checked for changes.",
        s.continuousIntervalMs.toFloat(), 300f..3000f, steps = 8,
      ) { v -> app.settings.update { it.copy(continuousIntervalMs = ((v / 100).roundToInt() * 100).toLong()) } }
    }

    SectionCard("Floating buttons") {
      LabeledSlider(
        "Fold into the edge bump after ${s.foldAfterSec} s",
        "Time without use before the buttons fold away. Tap the bump to bring them back. When " +
          "Copy & Translate is your assistant app, they disappear instead, until the next assist gesture.",
        s.foldAfterSec.toFloat(), 5f..120f, steps = 22,
      ) { v -> app.settings.update { it.copy(foldAfterSec = (v / 5).roundToInt() * 5) } }
    }

    SectionCard("Overlay") {
      LabeledSlider(
        "Background opacity: ${(s.overlayOpacity * 100).roundToInt()}%",
        null,
        s.overlayOpacity, 0.5f..1f, steps = 9,
      ) { v -> app.settings.update { it.copy(overlayOpacity = v) } }
    }

    AssistantSection()

    SectionCard("About") {
      Text(
        "Copy & Translate ${BuildConfig.VERSION_NAME}. Built on open-source software and openly licensed models.",
        style = MaterialTheme.typography.bodySmall,
      )
      OutlinedButton(onClick = onOpenLicenses) { Text("Open-source licenses") }
    }
  }
}

@Composable
private fun LabeledSlider(
  title: String,
  description: String?,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  steps: Int,
  onChange: (Float) -> Unit,
) {
  Column {
    Text(title)
    description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
  }
}

@Composable
private fun AssistantSection() {
  val context = LocalContext.current
  val app = context.app
  val s by app.settings.state.collectAsState()
  var selected by remember { mutableStateOf(AssistantService.isSelected(context)) }
  // The choice is made in the system settings, so look again whenever the user comes back.
  LifecycleResumeEffect(Unit) {
    selected = AssistantService.isSelected(context)
    onPauseOrDispose { }
  }
  SectionCard("Assistant") {
    Text(
      if (selected) "Copy & Translate is your assistant app." else "Copy & Translate is not your assistant app.",
      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
    Text(
      "Optional. As the assistant, the assist gesture (swipe from a bottom corner) or button shows the " +
        "floating buttons. Without use the buttons disappear again, so nothing " +
        "is drawn over your apps between uses. Translation and screenshots work without screen " +
        "recording. Turn on \"Use screenshot\" in the assistant settings. It replaces your current " +
        "assistant, including its voice input.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(if (s.translationOn) "Translate right away" else "Find text right away")
        Text(
          when {
            !s.assistTranslates && s.translationOn ->
              "The assist gesture shows the buttons and marks the text on screen, to copy. To translate, close the marks and tap the main button."
            !s.assistTranslates ->
              "The assist gesture only shows the buttons, for example to share a screenshot. Tap the main button when you need it."
            s.translationOn -> "The assist gesture shows the buttons and translates the screen."
            else -> "The assist gesture shows the buttons and marks the text on screen, to copy."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Switch(s.assistTranslates, { v -> app.settings.update { it.copy(assistTranslates = v) } })
    }
    OutlinedButton(onClick = { openAssistantSettings(context) }) { Text("Open assistant settings") }
  }
}

private fun openAssistantSettings(context: Context) {
  // The digital assistant picker on most devices; the default apps list as a fallback.
  val candidates = listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
  for (action in candidates) {
    try {
      context.startActivity(Intent(action))
      return
    } catch (_: ActivityNotFoundException) {
      continue
    }
  }
  Toast.makeText(context, "This device has no assistant settings screen", Toast.LENGTH_LONG).show()
}
