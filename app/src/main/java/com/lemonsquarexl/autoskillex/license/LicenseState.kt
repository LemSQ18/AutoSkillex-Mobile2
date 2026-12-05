package com.lemonsquarexl.autoskillex.license

sealed class LicenseState {
    data object Licensed : LicenseState()
    data class Trial(val minutesLeft: Long) : LicenseState()
    data object Expired : LicenseState()
}
