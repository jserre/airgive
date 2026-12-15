package app.airgive.beacon

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.airgive.R

/** État de l'émission, lu par l'écran du receveur. */
object BeaconStatus {
    enum class State { OFF, STARTING, ON, PROBLEM }

    var state by mutableStateOf(State.OFF)
        private set

    @get:StringRes
    var message by mutableStateOf(R.string.beacon_off)
        private set

    fun set(newState: State, @StringRes msg: Int) {
        state = newState
        message = msg
    }

    val active: Boolean get() = state == State.ON || state == State.STARTING || state == State.PROBLEM
}
