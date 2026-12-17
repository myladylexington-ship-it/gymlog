package com.gymlog.app.ui.exercises

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymlog.app.R
import com.gymlog.app.data.CardioFixedDimension
import com.gymlog.app.data.Exercise
import com.gymlog.app.data.ExerciseType
import com.gymlog.app.data.GymLogDatabase
import com.gymlog.app.data.RestTimerPreferences
import com.gymlog.app.data.displayName
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseListScreen(onExerciseClick: (Long) -> Unit) {
    val context = LocalContext.current
    val db = remember { GymLogDatabase.getDatabase(context) }
    val exerciseDao = db.exerciseDao()
    val exercises by exerciseDao.getAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingExercise by remember { mutableStateOf<Exercise?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.exercises_title)) })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_exercise))
            }
        }
    ) { padding ->
        val weightExercises = exercises.filter { it.type == ExerciseType.WEIGHT }
        val cardioExercises = exercises.filter { it.type == ExerciseType.CARDIO }

        if (exercises.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.exercises_empty))
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(16.dp)
            ) {
                if (weightExercises.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.exercise_type_weight),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    items(weightExercises, key = { it.id }) { exercise ->
                        ExerciseRow(
                            exercise = exercise,
                            onClick = { onExerciseClick(exercise.id) },
                            onEdit = { editingExercise = exercise },
                            onDelete = { scope.launch { exerciseDao.delete(exercise) } }
                        )
                    }
                }
                if (cardioExercises.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.exercise_type_cardio),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    items(cardioExercises, key = { it.id }) { exercise ->
                        ExerciseRow(
                            exercise = exercise,
                            onClick = { onExerciseClick(exercise.id) },
                            onEdit = { editingExercise = exercise },
                            onDelete = { scope.launch { exerciseDao.delete(exercise) } }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog || editingExercise != null) {
        val defaultRestSeconds = RestTimerPreferences.getDefaultRestSeconds(context)
        ExerciseDialog(
            existing = editingExercise,
            defaultRestSeconds = defaultRestSeconds,
            onDismiss = {
                showAddDialog = false
                editingExercise = null
            },
            onConfirm = { exercise ->
                scope.launch {
                    if (exercise.id != 0L) exerciseDao.update(exercise)
                    else exerciseDao.insert(exercise)
                }
                showAddDialog = false
                editingExercise = null
            }
        )
    }
}

@Composable
private fun ExerciseRow(
    exercise: Exercise,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    ListItem(
        headlineContent = { Text(exercise.displayName()) },
        supportingContent = exercise.restSeconds?.let { sec ->
            { Text(stringResource(R.string.exercise_rest_subtitle, sec)) }
        },
        modifier = Modifier.clickable(onClick = onClick),
        trailingContent = {
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
        }
    )
}

@Composable
private fun ExerciseDialog(
    existing: Exercise? = null,
    defaultRestSeconds: Int = RestTimerPreferences.DEFAULT_REST_SECONDS,
    onDismiss: () -> Unit,
    onConfirm: (Exercise) -> Unit
) {
    val isEdit = existing != null

    // Pre-fill the cardio fixed-value text in its display units (km vs m, min vs s).
    val initialFixedValueText = remember(existing) {
        val ex = existing ?: return@remember ""
        val v = ex.fixedValue ?: return@remember ""
        when (ex.cardioFixedDimension) {
            CardioFixedDimension.DISTANCE -> if (ex.distanceDisplayKm) (v / 1000).toString() else v.toString()
            CardioFixedDimension.TIME -> (v / 60).toString()
            null -> ""
        }
    }

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var selectedType by remember { mutableStateOf(existing?.type ?: ExerciseType.WEIGHT) }
    var fixedDimension by remember {
        mutableStateOf(existing?.cardioFixedDimension ?: CardioFixedDimension.DISTANCE)
    }
    var fixedValueText by remember { mutableStateOf(initialFixedValueText) }
    var distanceDisplayKm by remember { mutableStateOf(existing?.distanceDisplayKm ?: true) }
    var levelText by remember { mutableStateOf(existing?.level?.toString() ?: "") }
    var incrementText by remember { mutableStateOf(existing?.weightIncrementKg?.toString() ?: "2.5") }
    var restSecondsText by remember { mutableStateOf(existing?.restSeconds?.toString() ?: "") }

    fun parsedIncrement(): Double? = incrementText.toDoubleOrNull()?.takeIf { it > 0 }
    fun parsedRestSeconds(): Int? = restSecondsText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val isRestValid = restSecondsText.isBlank() ||
        (parsedRestSeconds()?.let { it in RestTimerPreferences.MIN_REST_SECONDS..RestTimerPreferences.MAX_REST_SECONDS } == true)

    fun buildExercise(): Exercise {
        val id = existing?.id ?: 0L
        val customRest = parsedRestSeconds()?.takeIf { it in RestTimerPreferences.MIN_REST_SECONDS..RestTimerPreferences.MAX_REST_SECONDS }
        if (selectedType == ExerciseType.WEIGHT) {
            return Exercise(
                id = id,
                name = name.trim(),
                type = ExerciseType.WEIGHT,
                weightIncrementKg = parsedIncrement() ?: 2.5,
                restSeconds = customRest
            )
        }
        val rawValue = fixedValueText.toIntOrNull()
        val fixedValue = when {
            rawValue == null -> null
            fixedDimension == CardioFixedDimension.DISTANCE && distanceDisplayKm -> rawValue * 1000
            fixedDimension == CardioFixedDimension.TIME -> rawValue * 60
            else -> rawValue
        }
        return Exercise(
            id = id,
            name = name.trim(),
            type = ExerciseType.CARDIO,
            cardioFixedDimension = fixedDimension,
            fixedValue = fixedValue,
            level = levelText.toIntOrNull(),
            distanceDisplayKm = distanceDisplayKm,
            restSeconds = customRest
        )
    }

    val previewExercise = buildExercise()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isEdit) R.string.dialog_edit_exercise_title
                    else R.string.dialog_add_exercise_title
                )
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_exercise_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedType == ExerciseType.WEIGHT,
                        onClick = { selectedType = ExerciseType.WEIGHT },
                        label = { Text(stringResource(R.string.exercise_type_weight)) },
                        enabled = !isEdit
                    )
                    FilterChip(
                        selected = selectedType == ExerciseType.CARDIO,
                        onClick = { selectedType = ExerciseType.CARDIO },
                        label = { Text(stringResource(R.string.exercise_type_cardio)) },
                        enabled = !isEdit
                    )
                }

                if (selectedType == ExerciseType.WEIGHT) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = incrementText,
                        onValueChange = { incrementText = it },
                        label = { Text(stringResource(R.string.field_weight_increment)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = parsedIncrement() == null,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (selectedType == ExerciseType.CARDIO) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.label_fixed_dimension),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = fixedDimension == CardioFixedDimension.DISTANCE,
                            onClick = { fixedDimension = CardioFixedDimension.DISTANCE },
                            label = { Text(stringResource(R.string.cardio_dimension_distance)) }
                        )
                        FilterChip(
                            selected = fixedDimension == CardioFixedDimension.TIME,
                            onClick = { fixedDimension = CardioFixedDimension.TIME },
                            label = { Text(stringResource(R.string.cardio_dimension_time)) }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (fixedDimension == CardioFixedDimension.DISTANCE) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = fixedValueText,
                                onValueChange = { fixedValueText = it },
                                label = {
                                    Text(
                                        stringResource(
                                            if (distanceDisplayKm) R.string.field_distance_km
                                            else R.string.field_distance_m
                                        )
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = distanceDisplayKm,
                                onClick = { distanceDisplayKm = true },
                                label = { Text("km") }
                            )
                            FilterChip(
                                selected = !distanceDisplayKm,
                                onClick = { distanceDisplayKm = false },
                                label = { Text("m") }
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = fixedValueText,
                            onValueChange = { fixedValueText = it },
                            label = { Text(stringResource(R.string.field_duration_minutes)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = levelText,
                        onValueChange = { levelText = it },
                        label = { Text(stringResource(R.string.field_level_optional)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (name.isNotBlank() && fixedValueText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            previewExercise.displayName(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = restSecondsText,
                    onValueChange = { restSecondsText = it },
                    label = { Text(stringResource(R.string.field_rest_seconds_optional)) },
                    supportingText = {
                        Text(stringResource(R.string.field_rest_seconds_hint, defaultRestSeconds))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = !isRestValid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val isValid = name.isNotBlank() && isRestValid && when (selectedType) {
                ExerciseType.WEIGHT -> parsedIncrement() != null
                ExerciseType.CARDIO -> fixedValueText.toIntOrNull() != null
            }
            TextButton(
                onClick = { onConfirm(buildExercise()) },
                enabled = isValid
            ) {
                Text(stringResource(if (isEdit) R.string.action_save else R.string.action_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
