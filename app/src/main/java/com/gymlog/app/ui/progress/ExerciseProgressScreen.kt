package com.gymlog.app.ui.progress

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gymlog.app.R
import com.gymlog.app.data.CardioFixedDimension
import com.gymlog.app.data.CardioProgressEntry
import com.gymlog.app.data.DistanceProgressEntry
import com.gymlog.app.data.Exercise
import com.gymlog.app.data.ExerciseType
import com.gymlog.app.data.GymLogDatabase
import com.gymlog.app.data.ProgressEntry
import com.gymlog.app.data.TimeProgressEntry
import com.gymlog.app.data.displayName
import com.gymlog.app.ui.common.formatMMSS
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseProgressScreen(exerciseId: Long, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { GymLogDatabase.getDatabase(context) }
    val sessionDao = db.workoutSessionDao()
    val exerciseDao = db.exerciseDao()

    var exercise by remember { mutableStateOf<Exercise?>(null) }
    var weightProgress by remember { mutableStateOf<List<ProgressEntry>>(emptyList()) }
    var cardioProgress by remember { mutableStateOf<List<CardioProgressEntry>>(emptyList()) }
    var timeProgress by remember { mutableStateOf<List<TimeProgressEntry>>(emptyList()) }
    var distanceProgress by remember { mutableStateOf<List<DistanceProgressEntry>>(emptyList()) }
    val modelProducer = remember { CartesianChartModelProducer() }

    LaunchedEffect(exerciseId) {
        exercise = exerciseDao.getById(exerciseId)
        exercise?.let { ex ->
            if (ex.type == ExerciseType.WEIGHT) {
                weightProgress = sessionDao.getWeightProgressForExercise(exerciseId)
                if (weightProgress.isNotEmpty()) {
                    modelProducer.runTransaction {
                        lineSeries { series(weightProgress.map { it.maxWeight }) }
                    }
                }
            } else if (ex.cardioFixedDimension == CardioFixedDimension.DISTANCE) {
                // Fixed distance: track time (lower is better)
                timeProgress = sessionDao.getTimeProgressForExercise(exerciseId)
                if (timeProgress.isNotEmpty()) {
                    modelProducer.runTransaction {
                        lineSeries { series(timeProgress.map { it.minDuration.toDouble() }) }
                    }
                }
            } else if (ex.cardioFixedDimension == CardioFixedDimension.TIME) {
                // Fixed time: track distance (higher is better)
                distanceProgress = sessionDao.getDistanceProgressForExercise(exerciseId)
                if (distanceProgress.isNotEmpty()) {
                    modelProducer.runTransaction {
                        lineSeries { series(distanceProgress.map { it.maxDistance.toDouble() }) }
                    }
                }
            } else {
                // Legacy cardio
                cardioProgress = sessionDao.getCardioProgressForExercise(exerciseId)
                if (cardioProgress.isNotEmpty()) {
                    modelProducer.runTransaction {
                        lineSeries { series(cardioProgress.map { it.maxDistance.toDouble() }) }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(exercise?.displayName() ?: stringResource(R.string.progress_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            val ex = exercise ?: return@Scaffold
            val hasData = when {
                ex.type == ExerciseType.WEIGHT -> weightProgress.isNotEmpty()
                ex.cardioFixedDimension == CardioFixedDimension.DISTANCE -> timeProgress.isNotEmpty()
                ex.cardioFixedDimension == CardioFixedDimension.TIME -> distanceProgress.isNotEmpty()
                else -> cardioProgress.isNotEmpty()
            }

            if (!hasData) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.progress_no_data, ex.displayName()))
                }
                return@Scaffold
            }

            CartesianChartHost(
                rememberCartesianChart(rememberLineCartesianLayer()),
                modelProducer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            val dateFormatter = DateTimeFormatter.ofPattern(
                stringResource(R.string.progress_date_pattern),
                Locale.getDefault()
            )

            when {
                ex.type == ExerciseType.WEIGHT && weightProgress.isNotEmpty() -> {
                    val latest = weightProgress.last()
                    val best = weightProgress.maxBy { it.maxWeight }
                    Text(
                        stringResource(R.string.progress_sessions, weightProgress.size),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_last_weight,
                            latest.maxWeight.toString(),
                            latest.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_best_weight,
                            best.maxWeight.toString(),
                            best.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                ex.cardioFixedDimension == CardioFixedDimension.DISTANCE && timeProgress.isNotEmpty() -> {
                    // Fixed distance: PB = lowest time
                    val latest = timeProgress.last()
                    val best = timeProgress.minBy { it.minDuration }
                    Text(
                        stringResource(R.string.progress_sessions, timeProgress.size),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_last_time,
                            formatMMSS(latest.minDuration),
                            latest.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_best_time,
                            formatMMSS(best.minDuration),
                            best.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                ex.cardioFixedDimension == CardioFixedDimension.TIME && distanceProgress.isNotEmpty() -> {
                    // Fixed time: PB = highest distance
                    val latest = distanceProgress.last()
                    val best = distanceProgress.maxBy { it.maxDistance }
                    Text(
                        stringResource(R.string.progress_sessions, distanceProgress.size),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_last_distance,
                            latest.maxDistance,
                            latest.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_best_distance,
                            best.maxDistance,
                            best.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                cardioProgress.isNotEmpty() -> {
                    // Legacy cardio
                    val latest = cardioProgress.last()
                    val best = cardioProgress.maxBy { it.maxDistance }
                    Text(
                        stringResource(R.string.progress_sessions, cardioProgress.size),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_last_distance,
                            latest.maxDistance,
                            latest.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(
                            R.string.progress_best_distance_legacy,
                            best.maxDistance,
                            best.date.format(dateFormatter)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
