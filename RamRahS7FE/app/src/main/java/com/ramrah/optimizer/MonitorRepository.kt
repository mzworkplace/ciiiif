package com.ramrah.optimizer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object MonitorRepository {
    private val _snapshot = MutableStateFlow<DeviceSnapshot?>(null)
    val snapshot = _snapshot.asStateFlow()

    private val _samples = MutableStateFlow<List<DeviceSnapshot>>(emptyList())
    val samples = _samples.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    @Synchronized
    fun publish(value: DeviceSnapshot) {
        _snapshot.value = value
        _samples.value = (_samples.value + value).takeLast(MAX_SAMPLES)
        _lastError.value = null
    }

    fun setRunning(value: Boolean) {
        _running.value = value
    }

    fun reportError(message: String) {
        _lastError.value = message
    }

    @Synchronized
    fun compactHistory() {
        val current = _samples.value
        _samples.value = if (current.size > 24) current.takeLast(24) else current
    }

    private const val MAX_SAMPLES = 120
}
