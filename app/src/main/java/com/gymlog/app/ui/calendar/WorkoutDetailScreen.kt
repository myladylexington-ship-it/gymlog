package com.gymlog.app.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gymlog.app.R
import com.gymlog.app.data.CardioFixedDimension
import com.gymlog.app.data.Exercise
import com.gymlog.app.data.ExerciseSet
import com.gymlog.app.data.ExerciseType
import com.gymlog.app.data.GymLogDatabase
import com.gymlog.app.data.SessionStatus
import com.gymlog.app.data.SetStatus
import com.gymlog.app.data.WorkoutSession
import com.gymlog.app.data.displayName
import com.gymlog.app.ui.common.formatMMSS
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutDetailScreen(
    sessionId: Long,
    onNavigateBack: () -> Unit,
    onDelete: () -> Unit = onNavigateBack,
    onReopen: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val db = remember { GymLogDatabase.getDatabase(context) }
    val sessionDao = db.workoutSessionDao()
    val exerciseDao = db.exerciseDao()
    val workoutDao = db.workoutDao()

    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<WorkoutSession?>(null) }
    var workoutName by remember { mutableStateOf<String?>(null) }
    var exerciseGroups by remember {
        mutableStateOf<List<Pair<Exercise, List<ExerciseSet>>>>(emptyList())
    }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReopenBlockedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        val s = sessionDao.getById(sessionId) ?: return@LaunchedEffect
        session = s
        workoutName = s.workoutId?.let { workoutDao.getById(it)?.name }

        val sets = sessionDao.getSetsForSession(sessionId)
        val grouped = groupSetsByExercise(sets)
        exerciseGroups = grouped.mapNotNull { (exerciseId, exerciseSets) ->
            val exercise = exerciseDao.getById(exerciseId)
            exercise?.let { it to exerciseSets }
        }
    }

    if (showReopenBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showReopenBlockedDialog = false },
            title = { Text(stringResource(R.string.dialog_reopen_blocked_title)) },
            text = { Text(stringResource(R.string.dialog_reopen_blocked_message)) },
            confirmButton = {
                TextButton(onClick = { showReopenBlockedDialog = false }) { Text(stringResource(R.string.action_ok)) }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.dialog_delete_workout_title)) },
            text = { Text(stringResource(R.string.dialog_delete_workout_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    scope.launch {
                        sessionDao.deleteById(sessionId)
                        onDelete()
                    }
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.workout_details_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (session?.status == SessionStatus.COMPLETED) {
                        IconButton(onClick = {
                            scope.launch {
                                val inProgress = sessionDao.getInProgressSession()
                                if (inProgress != null && inProgress.id != sessionId) {
                                    showReopenBlockedDialog = true
                                    return@launch
                                }
                                val s = sessionDao.getById(sessionId) ?: return@launch
                                sessionDao.update(
                                    s.copy(status = SessionStatus.IN_PROGRESS, completedAt = null)
                                )
                                onReopen(sessionId)
                            }
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.cd_reopen_workout))
                        }
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete_workout))
                    }
                }
            )
        }
    ) { padding ->
        val currentSession = session
        if (currentSession == null) return@Scaffold

        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Column {
                    Text(
                        text = workoutName ?: stringResource(R.string.workout_default_name),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            text = currentSession.date.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                when (currentSession.status) {
                                    SessionStatus.IN_PROGRESS -> R.string.status_in_progress
                                    SessionStatus.COMPLETED -> R.string.status_completed
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Exercise cards
            items(exerciseGroups) { (exercise, sets) ->
                ExerciseDetailCard(exercise = exercise, sets = sets)
            }
        }
    }
}

@Composable
private fun ExerciseDetailCard(exercise: Exercise, sets: List<ExerciseSet>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = exercise.displayName(),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Column headers
            if (exercise.type == ExerciseType.WEIGHT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.column_set_number),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.column_weight),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.column_reps),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(40.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(24.dp))
                }
            } else if (exercise.cardioFixedDimension != null) {
                // New-style cardio: single tracked dimension header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.column_set_number),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(
                            when (exercise.cardioFixedDimension) {
                                CardioFixedDimension.DISTANCE -> R.string.column_time
                                CardioFixedDimension.TIME -> R.string.column_distance
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(24.dp))
                }
            } else {
                // Legacy cardio
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.column_set_number),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.column_distance),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.column_duration),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(24.dp))
                }
            }

            HorizontalDivider()
            Spacer(modifier = Modifier.height(4.dp))

            sets.forEach { set ->
                if (exercise.type == ExerciseType.WEIGHT) {
                    WeightSetDetailRow(set)
                } else if (exercise.cardioFixedDimension != null) {
                    NewCardioSetDetailRow(set, exercise.cardioFixedDimension)
                } else {
                    CardioSetDetailRow(set)
                }
            }
        }
    }
}

@Composable
private fun WeightSetDetailRow(set: ExerciseSet) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${set.setNumber}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(28.dp)
        )
        Text(
            "${set.weightKg ?: "-"} kg",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(
            "${set.repsCompleted ?: "-"}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(40.dp)
        )
        SetStatusIcon(
            status = set.status,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun NewCardioSetDetailRow(set: ExerciseSet, fixedDimension: CardioFixedDimension) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${set.setNumber}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(28.dp)
        )
        Text(
            when (fixedDimension) {
                CardioFixedDimension.DISTANCE -> formatMMSS(set.durationSec)
                CardioFixedDimension.TIME -> "${set.distanceM ?: "-"} m"
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        SetStatusIcon(
            status = set.status,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun CardioSetDetailRow(set: ExerciseSet) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${set.setNumber}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(28.dp)
        )
        Text(
            "${set.distanceM ?: "-"} m",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(
            formatDuration(set.durationSec),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        SetStatusIcon(
            status = set.status,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun SetStatusIcon(status: SetStatus, modifier: Modifier = Modifier) {
    when (status) {
        SetStatus.EASY -> Icon(
            Icons.Default.ThumbUp,
            contentDescription = stringResource(R.string.status_easy),
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier
        )
        SetStatus.HARD -> Icon(
            Icons.Default.Whatshot,
            contentDescription = stringResource(R.string.status_hard),
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = modifier
        )
        SetStatus.PARTIAL -> Icon(
            Icons.Default.Remove,
            contentDescription = stringResource(R.string.status_partial),
            tint = MaterialTheme.colorScheme.secondary,
            modifier = modifier
        )
        SetStatus.FAILED -> Icon(
            Icons.Default.Close,
            contentDescription = stringResource(R.string.status_failed),
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier
        )
        SetStatus.PENDING -> Icon(
            Icons.Default.Remove,
            contentDescription = stringResource(R.string.status_pending),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
    }
}

internal fun formatDuration(seconds: Int?): String {
    if (seconds == null) return "-"
    val min = seconds / 60
    val sec = seconds % 60
    return "$min:%02d".format(sec)
}
