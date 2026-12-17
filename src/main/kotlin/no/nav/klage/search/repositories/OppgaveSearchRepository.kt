package no.nav.klage.search.repositories

import jakarta.persistence.EntityManager
import jakarta.persistence.criteria.CriteriaBuilder
import jakarta.persistence.criteria.Expression
import jakarta.persistence.criteria.Nulls
import jakarta.persistence.criteria.Order
import jakarta.persistence.criteria.Path
import jakarta.persistence.criteria.Root
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

enum class SortField {
    FRIST,
    MOTTATT,
    ALDER,
    PAA_VENT_FROM,
    PAA_VENT_TO,
    AVSLUTTET_AV_SAKSBEHANDLER,
    RETURNERT_FRA_ROL,
    VARSLET_FRIST,
    SENDT_TIL_TRYGDERETTEN,
}

enum class SortOrder {
    ASC,
    DESC,
}

/** Idents a dropdown can list. */
enum class IdentField {
    SAKSBEHANDLER,
    MEDUNDERSKRIVER,
    ROL,
}

/** What the fødselsnummer search needs to sort a behandling into the right group. */
data class BehandlingStatus(
    val id: UUID,
    val avsluttetAvSaksbehandler: LocalDateTime?,
    val feilregistrert: LocalDateTime?,
    val sattPaaVent: Boolean,
)

/** Runs oppgave searches as ID-only queries, so no entities are loaded. */
@Repository
@Transactional(readOnly = true)
class OppgaveSearchRepository(
    private val entityManager: EntityManager,
) {
    fun findIds(
        specification: Specification<Behandling>,
        sortField: SortField,
        sortOrder: SortOrder,
        limit: Int,
    ): List<UUID> {
        val builder = entityManager.criteriaBuilder
        val query = builder.createQuery(UUID::class.java)
        val root = query.from(Behandling::class.java)
        query
            .select(root.get(Behandling::id.name))
            .where(specification.toPredicate(root, query, builder))
            .orderBy(
                order(
                    builder = builder,
                    expression = root.sortExpression(builder = builder, sortField = sortField),
                    sortOrder = sortOrder,
                ),
                // Tie-breaker, so equal sort values give the same order every time.
                builder.asc(root.get<UUID>(Behandling::id.name)),
            )
        return entityManager.createQuery(query).setMaxResults(limit).resultList
    }

    fun count(specification: Specification<Behandling>): Long {
        val builder = entityManager.criteriaBuilder
        val query = builder.createQuery(Long::class.java)
        val root = query.from(Behandling::class.java)
        query
            .select(builder.count(root))
            .where(specification.toPredicate(root, query, builder))
        return entityManager.createQuery(query).singleResult
    }

    /** Distinct, non-null values of [identField] among the behandlinger that match [specification]. */
    fun findDistinctIdents(
        specification: Specification<Behandling>,
        identField: IdentField,
    ): Set<String> {
        val builder = entityManager.criteriaBuilder
        val query = builder.createQuery(String::class.java)
        val root = query.from(Behandling::class.java)
        val identPath: Path<String> =
            when (identField) {
                IdentField.SAKSBEHANDLER -> root.path(Behandling::tildeling).get(Tildeling::saksbehandlerident.name)
                IdentField.MEDUNDERSKRIVER -> root.path(Behandling::medunderskriver).get(MedunderskriverTildeling::saksbehandlerident.name)
                IdentField.ROL -> root.get(Behandling::rolIdent.name)
            }
        query
            .select(identPath)
            .distinct(true)
            .where(builder.and(builder.isNotNull(identPath), specification.toPredicate(root, query, builder)))
        return entityManager.createQuery(query).resultList.toSet()
    }

    /** Status per behandling, in the order of [ids]. Behandlinger that do not exist are left out. */
    fun findStatuses(ids: List<UUID>): List<BehandlingStatus> {
        if (ids.isEmpty()) {
            return emptyList()
        }
        val builder = entityManager.criteriaBuilder
        val query = builder.createTupleQuery()
        val root = query.from(Behandling::class.java)
        val idPath = root.get<UUID>(Behandling::id.name)
        val avsluttetPath = root.path(Behandling::ferdigstilling).get<LocalDateTime>(Ferdigstilling::avsluttetAvSaksbehandler.name)
        val feilregistrertPath = root.path(Behandling::feilregistrering).get<LocalDateTime>(Feilregistrering::registered.name)
        val sattPaaVentPath = root.path(Behandling::sattPaaVent).get<LocalDate>(SattPaaVent::from.name)
        query.select(builder.tuple(idPath, avsluttetPath, feilregistrertPath, sattPaaVentPath)).where(idPath.`in`(ids))
        val statuses =
            entityManager.createQuery(query).resultList.associate {
                it.get(idPath) to
                    BehandlingStatus(
                        id = it.get(idPath),
                        avsluttetAvSaksbehandler = it.get(avsluttetPath),
                        feilregistrert = it.get(feilregistrertPath),
                        sattPaaVent = it.get(sattPaaVentPath) != null,
                    )
            }
        return ids.mapNotNull { statuses[it] }
    }

    /**
     * The subset of [ids] that matches [specification].
     *
     * TODO(kabal-search-sammenligning): fjern findMatchingIds, findModified og findSortValues. Bare sammenligningen bruker dem.
     */
    fun findMatchingIds(
        specification: Specification<Behandling>,
        ids: Collection<UUID>,
    ): Set<UUID> {
        if (ids.isEmpty()) {
            return emptySet()
        }
        val builder = entityManager.criteriaBuilder
        val query = builder.createQuery(UUID::class.java)
        val root = query.from(Behandling::class.java)
        val idPath = root.get<UUID>(Behandling::id.name)
        query
            .select(idPath)
            .where(builder.and(idPath.`in`(ids), specification.toPredicate(root, query, builder)))
        return entityManager.createQuery(query).resultList.toSet()
    }

    /** Last modified per behandling. Behandlinger that do not exist are left out. */
    fun findModified(ids: Collection<UUID>): Map<UUID, LocalDateTime> {
        if (ids.isEmpty()) {
            return emptyMap()
        }
        val builder = entityManager.criteriaBuilder
        val query = builder.createTupleQuery()
        val root = query.from(Behandling::class.java)
        val idPath = root.get<UUID>(Behandling::id.name)
        val modifiedPath = root.get<LocalDateTime>(Behandling::modified.name)
        query.select(builder.tuple(idPath, modifiedPath)).where(idPath.`in`(ids))
        return entityManager.createQuery(query).resultList.associate { it.get(idPath) to it.get(modifiedPath) }
    }

    /** The value each behandling is sorted on, null when missing. Behandlinger that do not exist are left out. */
    fun findSortValues(
        ids: Collection<UUID>,
        sortField: SortField,
    ): Map<UUID, Any?> {
        if (ids.isEmpty()) {
            return emptyMap()
        }
        val builder = entityManager.criteriaBuilder
        val query = builder.createTupleQuery()
        val root = query.from(Behandling::class.java)
        val idPath = root.get<UUID>(Behandling::id.name)
        val sortExpression = root.sortExpression(builder = builder, sortField = sortField)
        query.select(builder.tuple(idPath, sortExpression)).where(idPath.`in`(ids))
        return entityManager.createQuery(query).resultList.associate { it.get(idPath) to it.get(sortExpression) }
    }

    /** Missing values sort last in both directions, as in OpenSearch. */
    private fun order(
        builder: CriteriaBuilder,
        expression: Expression<*>,
        sortOrder: SortOrder,
    ): Order =
        when (sortOrder) {
            SortOrder.ASC -> builder.asc(expression, Nulls.LAST)
            SortOrder.DESC -> builder.desc(expression, Nulls.LAST)
        }

    private fun Root<Behandling>.sortExpression(
        builder: CriteriaBuilder,
        sortField: SortField,
    ): Expression<*> =
        when (sortField) {
            SortField.FRIST -> path(Behandling::frist)
            SortField.MOTTATT -> path(Behandling::mottattKlageinstans)
            SortField.ALDER -> builder.coalesce(sendtTilTrygderetten(), path(Behandling::mottattKlageinstans))
            SortField.PAA_VENT_FROM -> path(Behandling::sattPaaVent).path(SattPaaVent::from)
            SortField.PAA_VENT_TO -> path(Behandling::sattPaaVent).path(SattPaaVent::to)
            SortField.AVSLUTTET_AV_SAKSBEHANDLER -> path(Behandling::ferdigstilling).path(Ferdigstilling::avsluttetAvSaksbehandler)
            SortField.RETURNERT_FRA_ROL -> get<LocalDateTime>(Behandling::rolReturnedDate.name)
            SortField.VARSLET_FRIST -> varsletFrist()
            SortField.SENDT_TIL_TRYGDERETTEN -> sendtTilTrygderetten()
        }

    /** Null for behandlinger that are not in Trygderetten. */
    private fun Root<Behandling>.sendtTilTrygderetten(): Expression<LocalDateTime> =
        subtypeAttribute(BehandlingITrygderetten::sendtTilTrygderetten.name)
}
