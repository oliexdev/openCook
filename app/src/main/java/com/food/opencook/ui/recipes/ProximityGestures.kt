/*
 *  openCook
 *  Copyright (C) 2026 olie.xdev <olie.xdeveloper@googlemail.com>
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.food.opencook.ui.recipes

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long a hand must stay over the sensor to count as "hold" rather than "wave". */
private const val HOLD_MS = 900L

/** Quiet time after a wave, so one pass of the hand never counts twice. */
private const val WAVE_GAP_MS = 400L

/** Whether this phone has a proximity sensor at all — no sensor, no gesture, no hint. */
@Composable
internal fun rememberHasProximitySensor(): Boolean {
    val context = LocalContext.current
    return remember { proximitySensor(context) != null }
}

private fun proximitySensor(context: Context): Sensor? =
    (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

/**
 * Touch-free control while cooking, through the proximity sensor next to the front camera —
 * the one that darkens the screen during a call. No permission, no camera, no microphone,
 * and kitchen noise doesn't matter:
 *  - a hand passing over it ([onWave]): shorter than [HOLD_MS];
 *  - a hand held over it ([onHold]): fires once after [HOLD_MS].
 *
 * Listens only while [enabled] and the screen is in the foreground. Something already in
 * front of the sensor when listening starts (a phone leaning against the wall) is ignored
 * until it moves away, so it can't fire a hold on its own.
 */
@Composable
internal fun ProximityGestures(enabled: Boolean, onWave: () -> Unit, onHold: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnWave by rememberUpdatedState(onWave)
    val currentOnHold by rememberUpdatedState(onHold)

    LifecycleResumeEffect(enabled) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (!enabled || manager == null || sensor == null) return@LifecycleResumeEffect onPauseOrDispose { }

        // Many sensors are binary (near = 0, far = maximumRange); others report centimetres.
        val nearBelow = sensor.maximumRange.coerceAtMost(5f)
        val listener = object : SensorEventListener {
            var first = true
            var near = false
            var blocked = false
            var held = false
            var nearAt = 0L
            var lastWave = 0L
            var holdJob: Job? = null

            override fun onSensorChanged(event: SensorEvent) {
                val isNear = event.values[0] < nearBelow
                val now = SystemClock.uptimeMillis()
                if (first) {
                    // The first report is the state at registration, not a movement.
                    first = false
                    near = isNear
                    blocked = isNear
                    return
                }
                if (isNear == near) return
                near = isNear
                if (isNear) {
                    if (blocked) return
                    nearAt = now
                    held = false
                    holdJob = scope.launch {
                        delay(HOLD_MS)
                        if (near && !blocked) {
                            held = true
                            currentOnHold()
                        }
                    }
                } else {
                    holdJob?.cancel()
                    if (blocked) {
                        blocked = false
                        return
                    }
                    if (!held && now - nearAt < HOLD_MS && now - lastWave > WAVE_GAP_MS) {
                        lastWave = now
                        currentOnWave()
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose {
            manager.unregisterListener(listener)
            listener.holdJob?.cancel()
        }
    }
}
