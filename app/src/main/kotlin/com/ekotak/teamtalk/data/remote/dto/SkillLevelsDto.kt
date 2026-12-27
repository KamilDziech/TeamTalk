package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

// ── Moje poziomy (`GET /api/domain-skills/me`) ───────────────────────────────
// Ta trasa, w odróżnieniu od reszty, pakuje odpowiedź w `{data:...}`.

@Serializable
data class MySkillsEnvelopeDto(val data: MySkillsDto = MySkillsDto())

@Serializable
data class MySkillsDto(
    val rows: List<DomainSkillRowDto> = emptyList(),
    val domains: List<MyDomainInfoDto> = emptyList(),
)

/**
 * Wiersz matrycy poziomów. `levels` bywa gołym szczeblem (`sredni`) albo
 * szczeblem z częścią (`sredni:teoria`) — normalizuje to `expandLevels`.
 * Pól edycyjnych panelu (`marks`, `assessedById`, `requiredSet`) nie czytamy:
 * widok pracownika ich nie pokazuje.
 */
@Serializable
data class DomainSkillRowDto(
    val domainId: String = "",
    val levels: List<String> = emptyList(),
    val assessed: Boolean = false,
    val requiredLevel: String? = null,
    val requiredPart: String? = null,
    val requiredUntil: String? = null,
    val note: String? = null,
)

@Serializable
data class MyDomainInfoDto(
    val id: String = "",
    val name: String = "",
    val kind: String = "",
    val desc: String = "",
    val goals: Map<String, String> = emptyMap(),
)
