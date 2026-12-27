package com.ekotak.teamtalk.data.mapper

import com.ekotak.teamtalk.data.remote.dto.DomainSkillRowDto
import com.ekotak.teamtalk.data.remote.dto.MyDomainInfoDto
import com.ekotak.teamtalk.data.remote.dto.MySkillsDto
import com.ekotak.teamtalk.domain.model.DomainSkillCell
import com.ekotak.teamtalk.domain.model.MySkills
import com.ekotak.teamtalk.domain.model.SkillDomainInfo
import com.ekotak.teamtalk.domain.model.SkillLevel
import com.ekotak.teamtalk.domain.model.SkillPart
import com.ekotak.teamtalk.domain.model.expandLevels

fun DomainSkillRowDto.toDomain(): DomainSkillCell = DomainSkillCell(
    domainId = domainId,
    levels = expandLevels(levels),
    assessed = assessed,
    requiredLevel = SkillLevel.from(requiredLevel),
    requiredPart = SkillPart.from(requiredPart) ?: SkillPart.PRAKTYKA,
    requiredUntil = requiredUntil,
    note = note?.takeIf { it.isNotBlank() },
)

fun MyDomainInfoDto.toDomain(): SkillDomainInfo = SkillDomainInfo(
    id = id,
    name = name,
    kind = kind,
    desc = desc,
    goals = goals,
)

fun MySkillsDto.toDomain(): MySkills = MySkills(
    cells = rows.map { it.toDomain() },
    domains = domains.map { it.toDomain() },
)
