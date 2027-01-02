package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

/** `GET /api/app-releases/check` — [release] puste = telefon ma najnowszą wersję. */
@Serializable
data class AppUpdateCheckDto(
    val release: AppReleaseDto? = null,
    /** Bez aktualizacji nie wolno iść dalej (liczone też po wersjach pominiętych). */
    val required: Boolean = false,
)

@Serializable
data class AppReleaseDto(
    val id: String,
    val versionCode: Int,
    val versionName: String = "",
    val notes: String = "",
    val size: Long = 0,
    val sha256: String,
)

/** Body `PUT /api/app-releases/device` — jaka wersja na którym telefonie. */
@Serializable
data class AppDeviceRequest(
    val installId: String,
    val versionCode: Int,
    val versionName: String,
    val model: String,
    val androidSdk: Int,
    val fcmToken: String? = null,
)
