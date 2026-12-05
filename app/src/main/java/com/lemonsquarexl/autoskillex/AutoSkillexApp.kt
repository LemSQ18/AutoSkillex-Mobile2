package com.lemonsquarexl.autoskillex

import android.app.Application
import com.lemonsquarexl.autoskillex.state.RotationRepository

class AutoSkillexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RotationRepository.init(this)
    }
}
