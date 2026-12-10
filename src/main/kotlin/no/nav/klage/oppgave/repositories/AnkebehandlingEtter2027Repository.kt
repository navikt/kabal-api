package no.nav.klage.oppgave.repositories

import jakarta.persistence.LockModeType
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.util.UUID

@Repository
interface AnkebehandlingEtter2027Repository : JpaRepository<AnkebehandlingEtter2027, UUID> {
    // Can be deleted after backfill
    @Query(
        """
        SELECT id FROM AnkebehandlingEtter2027
        WHERE kakaKvalitetsvurderingId IS NULL
        AND ferdigstilling.avsluttet IS NULL
        AND ferdigstilling.avsluttetAvSaksbehandler IS NULL
        AND feilregistrering IS NULL
        """,
    )
    fun findKakaBackfillCandidateIds(): List<UUID>

    fun findByFeilregistreringIsNullAndFerdigstillingIsNull(): List<AnkebehandlingEtter2027>

    // Can be deleted after backfill
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("FROM AnkebehandlingEtter2027 WHERE id = :id")
    fun findByIdForUpdate(
        @Param("id") id: UUID,
    ): AnkebehandlingEtter2027?

    @Query(
        """
        FROM AnkebehandlingEtter2027
        WHERE sakenGjelder.partId.value = :sakenGjelder
        AND ferdigstilling.avsluttet IS NOT NULL
        AND feilregistrering IS NULL
        AND kildeReferanse = :kildeReferanse
        AND ferdigstilling.avsluttetAvSaksbehandler < :dateLimit
        ORDER BY ferdigstilling.avsluttetAvSaksbehandler DESC
        """,
    )
    fun findPreviousAnker(
        sakenGjelder: String,
        kildeReferanse: String,
        dateLimit: LocalDateTime,
    ): List<AnkebehandlingEtter2027>
}
