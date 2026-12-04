package com.eillance.screentranslate.ui

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.eillance.screentranslate.capture.ScreenTranslateService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  /** Re-checked on resume, since permissions are granted in other screens. */
  private val permissionState = mutableStateOf(PermissionState())
  private val serviceRunning = mutableStateOf(false)

  private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val data = result.data
    if (result.resultCode == RESULT_OK && data != null) {
      ScreenTranslateService.start(this, result.resultCode, data)
      // Leave the app so the user lands where they want to translate.
      moveTaskToBack(true)
    }
  }

  private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
    refreshPermissions()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      AppTheme {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var showLicenses by rememberSaveable { mutableStateOf(false) }
        if (showLicenses) {
          LicensesScreen(onBack = { showLicenses = false })
          return@AppTheme
        }
        Scaffold(
          bottomBar = {
            FloatingBottomBar(selectedTab = tab, onSelectTab = { tab = it })
          },
        ) { padding ->
          when (tab) {
            0 -> HomeScreen(
              contentPadding = padding,
              permissions = permissionState.value,
              running = serviceRunning.value,
              onRequestOverlay = ::requestOverlayPermission,
              onRequestNotifications = ::requestNotificationPermission,
              onStart = ::requestProjection,
              onStop = { ScreenTranslateService.stop(this) },
              onOpenModels = { tab = 1 },
            )
            1 -> ModelsScreen(contentPadding = padding)
            else -> SettingsScreen(contentPadding = padding, onOpenLicenses = { showLicenses = true })
          }
        }
      }
    }

    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.RESUMED) {
        while (true) {
          refreshPermissions()
          serviceRunning.value = ScreenTranslateService.running
          delay(1000)
        }
      }
    }
  }

  private fun refreshPermissions() {
    permissionState.value = PermissionState(
      overlay = Settings.canDrawOverlays(this),
      notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED,
    )
  }

  private fun requestOverlayPermission() {
    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
  }

  private fun requestNotificationPermission() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  private fun requestProjection() {
    val mpm = getSystemService(MediaProjectionManager::class.java)
    // Overlay coordinates assume the whole display is captured, so ask for the full display
    // rather than offering "single app" sharing on Android 14+.
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
    } else {
      mpm.createScreenCaptureIntent()
    }
    projectionLauncher.launch(intent)
  }
}

data class PermissionState(val overlay: Boolean = false, val notifications: Boolean = false)

@Composable
private fun FloatingBottomBar(
  selectedTab: Int,
  onSelectTab: (Int) -> Unit,
) {
  val items = listOf(
    Triple("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Triple("Models", Icons.Filled.Download, Icons.Outlined.Download),
    Triple("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
  )
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 16.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.height(54.dp),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
      tonalElevation = 6.dp,
      shadowElevation = 8.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
      Row(
        modifier = Modifier
          .fillMaxHeight()
          .selectableGroup()
          .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        items.forEachIndexed { index, (label, selectedIcon, unselectedIcon) ->
          val selected = selectedTab == index
          val containerColor by animateColorAsState(
            if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            label = "tabContainer",
          )
          val contentColor by animateColorAsState(
            if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            label = "tabContent",
          )
          Column(
            modifier = Modifier
              .widthIn(min = 76.dp)
              .fillMaxHeight()
              .clip(CircleShape)
              .background(containerColor)
              .selectable(
                selected = selected,
                onClick = { onSelectTab(index) },
                role = Role.Tab,
              )
              .padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = if (selected) selectedIcon else unselectedIcon,
              contentDescription = null,
              tint = contentColor,
              modifier = Modifier.size(22.dp),
            )
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              color = contentColor,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
