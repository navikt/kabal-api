package no.nav.klage.search.repositories

import jakarta.persistence.EntityManager
import jakarta.persistence.criteria.CriteriaBuilder
import jakarta.persistence.criteria.Expression
import jakarta.persistence.criteria.Nulls
import jakarta.persistence.criteria.Order
import jakarta.persistence.criteria.Root
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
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
