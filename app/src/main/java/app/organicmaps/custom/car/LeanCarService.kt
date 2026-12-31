package app.organicmaps.custom.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import app.organicmaps.custom.ride.RideService

class LeanCarService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = LeanSession()
}

class LeanSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        ContextCompat.startForegroundService(carContext, Intent(carContext, RideService::class.java))
        return CarMapScreen(carContext)
    }
}
