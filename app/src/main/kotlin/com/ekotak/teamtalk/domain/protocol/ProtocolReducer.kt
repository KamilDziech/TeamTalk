package com.ekotak.teamtalk.domain.protocol

import com.ekotak.teamtalk.data.remote.dto.SpAttemptFileDto
import com.ekotak.teamtalk.data.remote.dto.SpAttemptNoteDto
import com.ekotak.teamtalk.data.remote.dto.SpComplianceDto
import com.ekotak.teamtalk.data.remote.dto.SpMeasureAttemptDto
import com.ekotak.teamtalk.data.remote.dto.SpEventDto
import com.ekotak.teamtalk.data.remote.dto.SpEvidenceDto
import com.ekotak.teamtalk.data.remote.dto.SpFittingDto
import com.ekotak.teamtalk.data.remote.dto.SpHistoryDto
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpKeyDto
import com.ekotak.teamtalk.data.remote.dto.SpNeedDto
import com.ekotak.teamtalk.data.remote.dto.SpNoteDto
import com.ekotak.teamtalk.data.remote.dto.SpPairDto
import com.ekotak.teamtalk.data.remote.dto.SpReviewDto
import com.ekotak.teamtalk.data.remote.dto.SpReviewsDto
import com.ekotak.teamtalk.data.remote.dto.SpSiteFieldDto
import com.ekotak.teamtalk.data.remote.dto.SpSiteValueDto
import com.ekotak.teamtalk.data.remote.dto.SpTextDto
import com.ekotak.teamtalk.data.remote.dto.StageProtocolDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * LUSTRO `stage-protocols/domain/protocol-fold.ts` po stronie telefonu.
 *
 * Telefon nie składa stanu od zera (nie zna szablonu z katalogu) — bierze
 * ostatni stan z serwera i nakłada na niego SWOJE niewysłane zdarzenia, żeby
 * ekipa w piwnicy widziała efekt kliknięcia od razu. Po wysłaniu serwer
 * odsyła pełny stan i ta kopia przestaje mieć znaczenie. Reguły (komplet
 * dowodów, punkt zamykający, gotowość etapu) muszą zgadzać się z API.
 */
object ProtocolReducer {

    private val CLOSED = setOf("done", "na")

    fun apply(base: StageProtocolDto, pending: List<SpEventDto>): StageProtocolDto {
        if (pending.isEmpty()) return base
        var s = base
        for (e in pending.sortedBy { it.occurredAt }) s = one(s, e)
        return recount(s)
    }

    private fun one(s: StageProtocolDto, e: SpEventDto): StageProtocolDto {
        val me = s.me.userId
        val p = e.payload
        return when {
            e.kind == "key.move" -> s.copy(
                site = s.site.copy(
                    key = SpKeyDto(str(p, "holder"), str(p, "note"), ids(p, "fileIds"), me, e.occurredAt),
                    keyHistory = listOfNotNull(s.site.key) + s.site.keyHistory,
                ),
            )
            e.target.startsWith("site:") -> s.copy(site = site(s, e, me))
            e.kind == "fitting.add" -> s.copy(pairs = s.pairs.map { addFitting(it, e) })
            e.kind == "fitting.remove" -> s.copy(pairs = s.pairs.map { removeFitting(it, e) })
            // `stage.approve` = stary zapis podpisu lidera — liczy się jak `stage.sign`.
            e.kind == "stage.approve" || e.kind == "stage.sign" -> s.copy(
                pairs = s.pairs.map {
                    val ready = it.items.isNotEmpty() && it.items.all { i -> i.status in CLOSED }
                    if (it.key == e.target && ready) {
                        it.copy(
                            signedBy = me,
                            signedAt = e.occurredAt,
                            signatureFileId = str(p, "fileId").ifBlank { null },
                            reviews = SpReviewsDto(),
                            rejection = null,
                            approvedBy = null,
                            approvedAt = null,
                        )
                    } else it
                },
            )
            e.kind == "stage.review" -> s.copy(pairs = s.pairs.map { if (it.key == e.target) review(it, e, me) else it })
            e.kind.startsWith("item.") -> s.copy(
                pairs = s.pairs.map { pair ->
                    if (pair.items.none { it.target == e.target }) {
                        pair
                    } else {
                        val items = pair.items.map { if (it.target == e.target) item(it, e, me, pair) else it }
                        pair.copy(items = items).let {
                            if (e.kind == "item.reject") {
                                it.copy(
                                    approvedAt = null,
                                    approvedBy = null,
                                    signedAt = null,
                                    signedBy = null,
                                    signatureFileId = null,
                                    reviews = SpReviewsDto(),
                                )
                            } else it
                        }
                    }
                },
            )
            else -> s
        }
    }

    private fun site(s: StageProtocolDto, e: SpEventDto, me: String): com.ekotak.teamtalk.data.remote.dto.SpSiteDto {
        val key = e.target.removePrefix("site:")
        val p = e.payload
        fun upd(f: SpSiteFieldDto): SpSiteFieldDto = when (e.kind) {
            "site.set" -> f.copy(
                label = if (key.startsWith("other:") && str(p, "label").isNotBlank()) str(p, "label") else f.label,
                current = SpSiteValueDto(
                    text = str(p, "text"),
                    mode = str(p, "mode").ifBlank { null },
                    callBeforeMin = p["callBeforeMin"]?.jsonPrimitive?.intOrNull,
                    fileIds = ids(p, "fileIds"),
                    by = me,
                    at = e.occurredAt,
                ),
                history = listOfNotNull(f.current) + f.history,
                confirmedHere = true,
            )
            "site.confirm" -> f.copy(confirmedHere = true)
            else -> f
        }
        val site = s.site
        return when {
            site.fields.any { it.key == key } -> site.copy(fields = site.fields.map { if (it.key == key) upd(it) else it })
            e.kind == "site.remove" -> site.copy(others = site.others.filterNot { it.key == key })
            site.others.any { it.key == key } -> site.copy(others = site.others.map { if (it.key == key) upd(it) else it })
            e.kind == "site.set" -> site.copy(others = site.others + upd(SpSiteFieldDto(key = key, label = str(p, "label"))))
            else -> site
        }
    }

    /** Lustro `stage.review` z API: odrzucenie kasuje podpis, komplet dwóch zatwierdza etap. */
    private fun review(pair: SpPairDto, e: SpEventDto, me: String): SpPairDto {
        val role = str(e.payload, "role")
        if (pair.signedAt == null || role !in setOf("engineer", "technolog")) return pair
        val rv = SpReviewDto(
            accepted = e.payload["accepted"]?.jsonPrimitive?.booleanOrNull == true,
            comment = str(e.payload, "comment"),
            by = me,
            at = e.occurredAt,
            role = role,
        )
        if (!rv.accepted) {
            return pair.copy(
                rejection = rv,
                signedAt = null,
                signedBy = null,
                signatureFileId = null,
                reviews = SpReviewsDto(),
                approvedAt = null,
                approvedBy = null,
            )
        }
        val reviews = if (role == "engineer") pair.reviews.copy(engineer = rv) else pair.reviews.copy(technolog = rv)
        val all = reviews.engineer?.accepted == true && reviews.technolog?.accepted == true
        return pair.copy(
            reviews = reviews,
            approvedBy = if (all) me else pair.approvedBy,
            approvedAt = if (all) e.occurredAt else pair.approvedAt,
        )
    }

    /** „−": złączka znika razem ze swoimi punktami (w dzienniku zostaje). */
    private fun removeFitting(pair: SpPairDto, e: SpEventDto): SpPairDto {
        if (pair.nodeId != e.target) return pair
        val n = e.payload["number"]?.jsonPrimitive?.intOrNull ?: return pair
        return pair.copy(
            fittings = pair.fittings.filterNot { n in it.numbers },
            items = pair.items.filterNot { it.repeat == "fitting" && it.instance == "Z$n" },
        )
    }

    private fun addFitting(pair: SpPairDto, e: SpEventDto): SpPairDto {
        if (pair.nodeId != e.target) return pair
        val numbers = (e.payload["numbers"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }?.filter { it > 0 }.orEmpty()
        val taken = pair.fittings.flatMap { it.numbers }.toSet()
        val fresh = numbers.distinct().filterNot { it in taken }.sorted()
        if (fresh.isEmpty()) return pair
        // Każda złączka osobno (user 2026-11-27) — jak fold w API: dawne „pary”
        // z jednego zdarzenia rozkładamy na pojedyncze numery.
        val fittings = fresh.map { SpFittingDto(it.toString(), listOf(it)) }
        val items = pair.items.toMutableList()
        for (fitting in fittings) {
            val added = pair.templates.filter { it.repeat == "fitting" }.map {
                it.copy(target = "${pair.key}|${it.itemId}#Z${fitting.id}", instance = "Z${fitting.id}", instanceLabel = "złączka ${fitting.id}")
            }
            // Nowe instancje stają w liście za ostatnią instancją swojego punktu.
            for (a in added) {
                val last = items.indexOfLast { it.itemId == a.itemId }
                if (last >= 0) items.add(last + 1, a) else items.add(a)
            }
        }
        return pair.copy(fittings = pair.fittings + fittings, items = items)
    }

    private fun item(it: SpItemDto, e: SpEventDto, me: String, pair: SpPairDto): SpItemDto {
        val p = e.payload
        val note = str(p, "comment").ifBlank { str(p, "reason") }.ifBlank { str(p, "note") }.ifBlank { null }
        var st = it.copy(history = it.history + SpHistoryDto(e.kind, me, e.occurredAt, note))
        when (e.kind) {
            "item.evidence" -> {
                val files = (p["files"] as? JsonArray).orEmpty().mapNotNull { f ->
                    val o = f as? JsonObject ?: return@mapNotNull null
                    val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    SpEvidenceDto(id, o["kind"]?.jsonPrimitive?.contentOrNull ?: "photo", me, e.occurredAt)
                }
                val gallery = (p["files"] as? JsonArray).orEmpty().any {
                    (it as? JsonObject)?.get("source")?.jsonPrimitive?.contentOrNull == "gallery"
                }
                st = st.copy(
                    evidence = st.evidence + files,
                    texts = if (str(p, "text").isNotBlank()) {
                        // „Zastąp” notatkę — jak fold w API: stara zostaje, ale nieaktualna.
                        val old = str(p, "replaceText")
                        st.texts.map { t -> if (old.isNotBlank() && t.at == old) t.copy(replaced = true) else t } +
                            SpTextDto(str(p, "text"), me, e.occurredAt)
                    } else st.texts,
                    flags = if (gallery && "gallery" !in st.flags) st.flags + "gallery" else st.flags,
                )
            }
            "item.replace" -> st = st.copy(
                evidence = st.evidence.map { ev -> if (ev.fileId == str(p, "fileId")) ev.copy(replaced = true) else ev },
            )
            "item.answer" -> st = st.copy(answer = p["value"]?.jsonPrimitive?.contentOrNull)
            "item.measure" -> {
                fun n(k: String) = p[k]?.jsonPrimitive?.doubleOrNull
                val files = (p["files"] as? JsonArray).orEmpty().mapNotNull { f ->
                    val o = f as? JsonObject ?: return@mapNotNull null
                    val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    SpAttemptFileDto(id, o["role"]?.jsonPrimitive?.contentOrNull ?: "photo")
                }
                val attempt = SpMeasureAttemptDto(
                    id = str(p, "attemptId").ifBlank { e.clientId },
                    passed = p["passed"]?.jsonPrimitive?.booleanOrNull == true,
                    cancelled = p["cancelled"]?.jsonPrimitive?.booleanOrNull == true,
                    startBar = n("startBar"), endBar = n("endBar"), dropBar = n("dropBar"),
                    tempStartC = n("tempStartC"), tempEndC = n("tempEndC"), durationMin = n("durationMin"),
                    reasons = str(p, "reasons"), source = str(p, "source"),
                    files = files, by = me, at = e.occurredAt,
                )
                st = st.copy(measureResult = p, measureAttempts = st.measureAttempts + attempt)
            }
            "item.measure_note" -> {
                val id = str(p, "attemptId")
                val fileId = p["fileId"]?.jsonPrimitive?.contentOrNull
                if (str(p, "text").isNotBlank() || fileId != null) {
                    st = st.copy(measureAttempts = st.measureAttempts.map { a ->
                        if (a.id == id) a.copy(notes = a.notes + SpAttemptNoteDto(str(p, "text"), fileId, me, e.occurredAt)) else a
                    })
                }
            }
            "item.compliance" -> {
                val ok = p["ok"]?.jsonPrimitive?.booleanOrNull == true
                st = st.copy(
                    complianceResult = SpComplianceDto(ok, str(p, "note"), me, e.occurredAt),
                    decision = null,
                    doneAt = if (ok) st.doneAt else null,
                    doneBy = if (ok) st.doneBy else null,
                )
            }
            "item.approve" -> {
                val others = pair.items.filter { !it.final && it.target != st.target }
                val blocked = st.final && others.any { o -> o.status !in CLOSED }
                if (requirements(st).third && !blocked) {
                    st = st.copy(doneAt = e.occurredAt, doneBy = me, na = null, fix = null)
                }
            }
            "item.na" -> if (st.naAllowed && note != null) {
                st = st.copy(na = SpNoteDto(reason = note, by = me, at = e.occurredAt), fix = null)
            }
            "item.reject" -> st = st.copy(
                fix = SpNoteDto(comment = note ?: "", by = me, at = e.occurredAt),
                doneAt = null,
                doneBy = null,
                na = null,
            )
        }
        return refresh(st)
    }

    /** (ma, potrzeba, komplet) — ten sam rachunek co `requirements()` w API. */
    fun requirements(st: SpItemDto): Triple<Int, Int, Boolean> {
        val live = st.evidence.filterNot { it.replaced }
        val photos = live.count { it.kind == "photo" }
        val videos = live.count { it.kind == "video" }
        var have = 0
        var total = 0
        if (st.photoMin > 0) { total += st.photoMin; have += minOf(photos, st.photoMin) }
        if (st.videoMin > 0) { total += st.videoMin; have += minOf(videos, st.videoMin) }
        if (st.kind in setOf("number", "text", "choice")) { total += 1; if (!st.answer.isNullOrBlank()) have += 1 }
        if (st.measure != null) {
            total += 1
            if (st.measureResult?.get("passed")?.jsonPrimitive?.booleanOrNull == true) have += 1
        }
        if (st.compliance != null) {
            total += 1
            val c = st.complianceResult
            if (c != null && (c.ok || st.decision?.accepted == true)) have += 1
        }
        if (total == 0) return Triple(0, 0, true)
        return Triple(have, total, have >= total)
    }

    private fun refresh(st: SpItemDto): SpItemDto {
        val (have, total, complete) = requirements(st)
        val c = st.complianceResult
        val status = when {
            st.fix != null -> "fix"
            c != null && !c.ok && st.decision == null -> "nc_pending"
            c != null && !c.ok && st.decision?.accepted == false -> "nc_rejected"
            st.na != null -> "na"
            st.doneAt != null -> "done"
            st.evidence.isNotEmpty() || st.answer != null || st.measureResult != null || c != null || st.texts.any { !it.replaced } -> "in_progress"
            else -> "todo"
        }
        return st.copy(complete = complete, need = SpNeedDto(have, total), status = status)
    }

    /** Liczniki etapów, blokada punktu zamykającego i braki części wspólnej. */
    private fun recount(s: StageProtocolDto): StageProtocolDto {
        val pairs = s.pairs.map { pair ->
            val openOthers = pair.items.any { !it.final && it.status !in CLOSED }
            val items = pair.items.map { it.copy(locked = it.final && openOthers && it.status !in CLOSED) }
            val done = items.count { it.status in CLOSED }
            val ready = items.isNotEmpty() && done == items.size
            val status = when {
                pair.approvedAt != null && ready -> "approved"
                pair.signedAt != null && ready -> "signed"
                ready -> "ready"
                items.any { it.status != "todo" } -> "in_progress"
                else -> "not_started"
            }
            pair.copy(items = items, done = done, total = items.size, status = status,
                approvedAt = if (ready) pair.approvedAt else null,
                signedAt = if (ready) pair.signedAt else null)
        }
        val missing = (s.site.fields + s.site.others).count { !it.confirmedHere }
        return s.copy(
            pairs = pairs,
            done = pairs.sumOf { it.done },
            total = pairs.sumOf { it.total },
            site = s.site.copy(missing = missing, confirmed = missing == 0),
        )
    }

    private fun str(o: JsonObject, k: String): String = o[k]?.jsonPrimitive?.contentOrNull ?: ""
    private fun ids(o: JsonObject, k: String): List<String> =
        (o[k] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
}
