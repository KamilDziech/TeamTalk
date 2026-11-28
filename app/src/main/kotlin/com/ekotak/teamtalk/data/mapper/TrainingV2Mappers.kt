package com.ekotak.teamtalk.data.mapper

import com.ekotak.teamtalk.data.remote.dto.AttemptQuestionDto
import com.ekotak.teamtalk.data.remote.dto.AttemptResultDto
import com.ekotak.teamtalk.data.remote.dto.AttemptStateDto
import com.ekotak.teamtalk.data.remote.dto.PlayerStateDto
import com.ekotak.teamtalk.data.remote.dto.RankingDto
import com.ekotak.teamtalk.data.remote.dto.RankingRowDto
import com.ekotak.teamtalk.data.remote.dto.ReviewItemDto
import com.ekotak.teamtalk.data.remote.dto.TrainingFolderDto
import com.ekotak.teamtalk.data.remote.dto.TrainingTreeDto
import com.ekotak.teamtalk.domain.model.AssignmentStatus
import com.ekotak.teamtalk.domain.model.AttemptQuestion
import com.ekotak.teamtalk.domain.model.AttemptResult
import com.ekotak.teamtalk.domain.model.AttemptState
import com.ekotak.teamtalk.domain.model.AttemptStatus
import com.ekotak.teamtalk.domain.model.LessonChangeInfo
import com.ekotak.teamtalk.domain.model.LessonInterruption
import com.ekotak.teamtalk.domain.model.PlayerState
import com.ekotak.teamtalk.domain.model.QuestionKind
import com.ekotak.teamtalk.domain.model.RankingRow
import com.ekotak.teamtalk.domain.model.ReviewItem
import com.ekotak.teamtalk.domain.model.TrainingFolder
import com.ekotak.teamtalk.domain.model.TrainingRanking
import com.ekotak.teamtalk.domain.model.TrainingTree

/** DTO Szkoleń v2 → model domenowy. */

fun TrainingFolderDto.toDomain() = TrainingFolder(
    id = id,
    parentId = parentId,
    name = name,
    position = position,
    lessonCount = lessonCount,
    passedCount = passedCount,
    todoCount = todoCount,
    rankPosition = rankPosition,
    rankOf = rankOf,
)

fun TrainingTreeDto.toDomain() = TrainingTree(
    folders = folders.map { it.toDomain() },
    lessons = lessons.map { it.toDomain() },
    rankPosition = rankPosition,
    rankOf = rankOf,
)

fun RankingRowDto.toDomain() = RankingRow(
    position = position,
    userId = userId,
    name = name,
    lessonsPassed = lessonsPassed,
    correct = correct,
    total = total,
    percent = percent,
    durationSec = durationSec,
    me = me,
)

fun RankingDto.toDomain() = TrainingRanking(
    folderName = folder?.name,
    folderPath = folder?.path.orEmpty(),
    rows = rows.map { it.toDomain() },
    me = me?.toDomain(),
    lessonCount = lessonCount,
)

fun AttemptQuestionDto.toDomain() = AttemptQuestion(
    id = id,
    position = position,
    prompt = prompt,
    kind = QuestionKind.from(kind),
    options = options,
    critical = critical,
    deadlineAt = deadlineAt,
)

fun AttemptResultDto.toDomain() = AttemptResult(
    score = score,
    passed = passed,
    passThreshold = passThreshold,
    correctCount = correctCount,
    total = total,
    criticalTotal = criticalTotal,
    criticalCorrect = criticalCorrect,
    durationSec = durationSec,
    failStreak = failStreak,
    managerNotified = managerNotified,
    assignmentPassed = assignmentPassed,
    rankScore = rankScore,
    rankDurationSec = rankDurationSec,
    attemptsCounted = attemptsCounted,
    expiresAt = expiresAt,
)

fun AttemptStateDto.toDomain() = AttemptState(
    attemptId = attemptId,
    status = AttemptStatus.from(status),
    total = total,
    answered = answered,
    secondsPerQuestion = secondsPerQuestion,
    serverNow = serverNow,
    question = question?.toDomain(),
    result = result?.toDomain(),
)

fun PlayerStateDto.toDomain() = PlayerState(
    assignmentId = assignmentId,
    lesson = lesson.toDomain(),
    status = AssignmentStatus.from(status),
    score = score,
    failStreak = failStreak,
    poolSize = poolSize,
    criticalCount = criticalCount,
    questionsInTest = questionsInTest,
    videoPositionSec = video.positionSec,
    videoWatchedSec = video.watchedSec,
    videoCompleted = video.completed,
    testLocked = testLocked,
    openAttempt = openAttempt?.toDomain(),
    lastInterrupted = lastInterrupted?.let { LessonInterruption(it.attemptId, it.answered, it.total, it.at) },
    lastChange = lastChange?.let { LessonChangeInfo(it.version, it.kind == "major", it.note, it.at) },
    rankScore = rankScore,
    rankDurationSec = rankDurationSec,
)

fun ReviewItemDto.toDomain() = ReviewItem(
    questionId = questionId,
    prompt = prompt,
    critical = critical,
    fromSec = fromSec,
    toSec = toSec,
    late = late,
)
