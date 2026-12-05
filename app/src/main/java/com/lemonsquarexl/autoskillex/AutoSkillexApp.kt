package com.lemonsquarexl.autoskillex

import android.app.Application
import com.lemonsquarexl.autoskillex.license.LicenseManager
import com.lemonsquarexl.autoskillex.state.RotationRepository

class AutoSkillexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RotationRepository.init(this)
        LicenseManager.init(this)
    }
}
