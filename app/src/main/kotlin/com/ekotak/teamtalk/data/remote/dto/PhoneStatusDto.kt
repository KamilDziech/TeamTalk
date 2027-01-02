package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

/** Body `PUT /api/phone-status` — stan nagrywania na telefonie służbowym. */
@Serializable
data class PhoneStatusRequest(
    val model: String,
    val callLogGranted: Boolean,
    val phoneStateGranted: Boolean,
    val audioGranted: Boolean,
    /** null = bez zgody nie da się sprawdzić kart. */
    val simCount: Int?,
    /** Wybrana karta; null = wszystkie. */
    val simLabel: String?,
    /** Czy po ostatniej rozmowie był plik nagrania; null = jeszcze nie wiadomo. */
    val recorderOk: Boolean?,
    val recorderCheckedAt: String?,
)
