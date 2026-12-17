package com.gymlog.app.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymlog.app.R
import com.gymlog.app.data.GymLogDatabase
import com.gymlog.app.data.RestTimerPreferences
import com.gymlog.app.data.backup.BackupService
import com.gymlog.app.data.backup.DataReplaced
import com.gymlog.app.data.backup.ImportPreview
import com.gymlog.app.service.RestTimerService
import com.gymlog.app.ui.workout.ActiveWorkoutStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val service = remember {
        BackupService(GymLogDatabase.getDatabase(context).backupDao(), onDataReplaced = {
            ActiveWorkoutStore.clear()
            DataReplaced.signal()
            // A leftover rest timer would point at a session id that now means something else.
            val timer = RestTimerService.timerState.value
            if (timer.isRunning || timer.sessionId != null) RestTimerService.stop(context)
        })
    }
    val appVersion = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }
    // The picked file survives rotation; its preview (not saveable) is rebuilt from it.
    var pickedUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingImport by remember { mutableStateOf<ImportPreview?>(null) }
    var defaultRestSeconds by remember { mutableIntStateOf(RestTimerPreferences.getDefaultRestSeconds(context)) }
    var restSecondsText by remember { mutableStateOf(defaultRestSeconds.toString()) }
    val restPresets = listOf(60, 90, 120, 180)

    // Runs [work] off the main thread with the buttons disabled; its result or error goes to
    // the snackbar. A null result means "nothing to announce" (e.g. the confirm dialog opened).
    fun runBackupTask(work: suspend () -> String?) {
        busy = true
        scope.launch {
            val message = try {
                runToCompletion { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                localizedBackupErrorMessage(context, e)
            }
            busy = false
            message?.let { snackbar.showSnackbar(it) }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // picker cancelled
        runBackupTask {
            val export = service.export(appVersion)
            openForOverwrite { mode -> context.contentResolver.openOutputStream(uri, mode) }
                ?.use { it.write(export.json.toByteArray()) }
                ?: throw IOException("could not open $uri")
            context.getString(
                R.string.settings_exported,
                localizedWorkoutCount(context, export.workoutCount)
            )
        }
    }

    fun previewPicked(uri: Uri) = runBackupTask {
        try {
            val text = context.contentResolver.openInputStream(uri)?.use { readBackupText(it) }
                ?: throw IOException("could not open $uri")
            val preview = service.preview(text)
            withContext(Dispatchers.Main) { pendingImport = preview }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { pickedUri = null }
            throw e
        }
        null
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // picker cancelled
        pickedUri = uri
        previewPicked(uri)
    }

    // After a rotation the dialog's preview is gone but the picked file is remembered.
    LaunchedEffect(Unit) {
        // busy covers a picker result delivered on recreation that already started a preview.
        pickedUri?.let { if (pendingImport == null && !busy) previewPicked(it) }
    }

    // A ROM without a document picker would otherwise crash on launch.
    fun launchPicker(launch: () -> Unit) {
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(context.getString(R.string.settings_no_file_manager)) }
        }
    }

    // Stay put while an export or import runs, so the user sees how it ended.
    BackHandler(enabled = busy) {}

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, enabled = !busy) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_rest_timer_heading), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_rest_timer_description),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                restPresets.forEach { preset ->
                    FilterChip(
                        selected = defaultRestSeconds == preset,
                        onClick = {
                            defaultRestSeconds = preset
                            restSecondsText = preset.toString()
                            RestTimerPreferences.setDefaultRestSeconds(context, preset)
                        },
                        label = { Text("${preset}s") },
                    )
                }
            }
            val parsedCustomRest = restSecondsText.trim().toIntOrNull()
            val isCustomRestValid = parsedCustomRest != null &&
                parsedCustomRest in RestTimerPreferences.MIN_REST_SECONDS..RestTimerPreferences.MAX_REST_SECONDS
            OutlinedTextField(
                value = restSecondsText,
                onValueChange = { newText ->
                    restSecondsText = newText
                    val parsed = newText.trim().toIntOrNull()
                    if (parsed != null && parsed in RestTimerPreferences.MIN_REST_SECONDS..RestTimerPreferences.MAX_REST_SECONDS) {
                        defaultRestSeconds = parsed
                        RestTimerPreferences.setDefaultRestSeconds(context, parsed)
                    }
                },
                label = { Text(stringResource(R.string.settings_default_rest_field)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = !isCustomRestValid,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.settings_backup_heading), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_backup_description),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { launchPicker { exportLauncher.launch(backupFileName(LocalDate.now())) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_export_data)) }
            OutlinedButton(
                // Some file managers label .json as text/plain or octet-stream.
                onClick = { launchPicker { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_import_data)) }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.settings_app_version, appVersion),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    pendingImport?.let { preview ->
        AlertDialog(
            onDismissRequest = { pendingImport = null; pickedUri = null },
            title = { Text(stringResource(R.string.dialog_replace_data_title)) },
            text = { Text(localizedImportConfirmText(context, preview)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    pickedUri = null
                    runBackupTask {
                        service.import(preview)
                        context.getString(
                            R.string.settings_imported,
                            localizedWorkoutCount(context, preview.fileWorkouts)
                        )
                    }
                }) { Text(stringResource(R.string.action_replace)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null; pickedUri = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
