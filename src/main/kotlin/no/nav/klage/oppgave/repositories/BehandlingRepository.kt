package no.nav.klage.oppgave.repositories

import jakarta.persistence.QueryHint
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.domain.behandling.Behandling
import org.hibernate.jpa.HibernateHints.HINT_FETCH_SIZE
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.LocalDateTime
import java.util.UUID
import java.util.stream.Stream

private val trygderettenTypes =
    listOf(
        Type.ANKE_I_TRYGDERETTEN_FOER_2027,
        Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
    )

data class UnassignedBehandlingWithInngaaendeDokument(
    val behandlingId: UUID,
    val fagsakId: String?,
    val arkivsaksnummer: String?,
    val behandlingCreated: LocalDateTime,
    val dokumentId: UUID,
    val dokumentCreated: LocalDateTime,
    val journalpostId: String?,
)

data class BehandlingIdProjection(
    val id: UUID,
)

interface BehandlingRepository :
    JpaRepository<Behandling, UUID>,
    JpaSpecificationExecutor<Behandling> {
    fun findByFagsystemAndKildeReferanseAndFeilregistreringIsNullAndTypeIn(
        fagsystem: Fagsystem,
        kildeReferanse: String,
        type: List<Type>,
    ): List<Behandling>

    fun findByFagsystemAndKildeReferanseAndFeilregistreringIsNull(
        fagsystem: Fagsystem,
        kildeReferanse: String,
    ): List<Behandling>

    fun findByFagsystemAndFagsakIdAndFeilregistreringIsNull(
        fagsystem: Fagsystem,
        fagsakId: String,
    ): List<Behandling>

    fun findByGosysOppgaveIdAndFeilregistreringIsNullAndFerdigstillingIsNull(gosysOppgaveId: Long): List<Behandling>

    /** Medunderskrivere on open behandlinger that have no medunderskriver enhet yet. */
    @Query(
        """
            select distinct b.medunderskriver.saksbehandlerident
            from Behandling b
            where b.medunderskriver.saksbehandlerident is not null
            and b.medunderskriver.enhet is null
            and b.ferdigstilling.avsluttetAvSaksbehandler is null
            and b.feilregistrering.registered is null
        """,
    )
    fun findMedunderskrivereWithoutEnhetOnOpenBehandlinger(): List<String>

    /** Bulk update: no entities are loaded, and Envers writes no revisions. */
    @Modifying
    @Query(
        """
            update Behandling b
            set b.medunderskriver.enhet = :enhet
            where b.medunderskriver.saksbehandlerident = :navIdent
            and b.medunderskriver.enhet is null
            and b.ferdigstilling.avsluttetAvSaksbehandler is null
            and b.feilregistrering.registered is null
        """,
    )
    fun setMedunderskriverEnhetOnOpenBehandlinger(
        navIdent: String,
        enhet: String,
    ): Int

    @Query(
        value = """
            SELECT id
            FROM klage.behandling
            WHERE trygderetten_saksnummer = :trygderettenSaksnummer
            AND feilregistrering_registered IS NULL
        """,
        nativeQuery = true,
    )
    fun findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(trygderettenSaksnummer: String): List<UUID>

    @Query(
        value = """
            SELECT id
            FROM klage.behandling
            WHERE behandling_type IN (
                'anke_foer_2027',
                'anke_i_trygderetten_foer_2027',
                'gjenopptak',
                'gjenopptak_i_trygderetten'
            )
            AND dato_behandling_avsluttet IS NULL
            AND dato_behandling_avsluttet_av_saksbehandler IS NULL
            AND feilregistrering_registered IS NULL
            AND kant_reference IS NULL
            ORDER BY id
            LIMIT :limit
        """,
        nativeQuery = true,
    )
    fun findKantBackfillCandidateIds(limit: Int): List<UUID>

    fun findByFerdigstillingAvsluttetIsNullAndFerdigstillingAvsluttetAvSaksbehandlerIsNotNullAndFeilregistreringIsNull(): List<Behandling>

    fun findByFeilregistreringIsNull(): List<Behandling>

    fun findByFerdigstillingIsNull(): List<Behandling>

    fun findByFerdigstillingIsNullAndFeilregistreringIsNull(): List<Behandling>

    fun findByFerdigstillingIsNullAndFeilregistreringIsNullAndRolIdentIsNotNull(): List<Behandling>

    fun findByFerdigstillingIsNullAndFeilregistreringIsNullAndMedunderskriverIsNotNull(): List<Behandling>

    fun findByFerdigstillingIsNullAndFeilregistreringIsNullAndTildelingIsNotNull(): List<Behandling>

    @Query(
        """
            select b
            from Behandling b
            left join fetch b.hjemler h
            where b.ferdigstilling is null
            and b.feilregistrering is null
        """,
    )
    fun findByFerdigstillingIsNullAndFeilregistreringIsNullWithHjemler(): List<Behandling>

    @Query(
        """
            select distinct new no.nav.klage.oppgave.repositories.UnassignedBehandlingWithInngaaendeDokument(
                b.id, b.fagsakId, b.arkivsaksnummer, b.created, d.id, d.created, r.journalpostId
            )
            from Behandling b, DokumentUnderArbeidAsHoveddokument d
            left join d.dokarkivReferences r
            where d.behandlingId = b.id
            and b.ferdigstilling is null
            and b.feilregistrering is null
            and b.tildeling.saksbehandlerident is null
            and b.type in :types
            and d.dokumentType = :kjennelseFraTrygderetten
        """,
    )
    fun findUnassignedWithKjennelseFraTrygderetten(
        types: List<Type> = trygderettenTypes,
        kjennelseFraTrygderetten: DokumentType = DokumentType.KJENNELSE_FRA_TRYGDERETTEN,
    ): List<UnassignedBehandlingWithInngaaendeDokument>

    /**
     * Finds open behandlinger with ANNEN_INNGAAENDE_POST from Trygderetten where no saksbehandler
     * has held the behandling at any time since the document was created. That is, the behandling
     * was not assigned when the document was created, and has not been assigned afterwards.
     * Uses tildelingHistorikk, where each row is the tildeling state from its tidspunkt onwards.
     */
    @Query(
        """
            select distinct new no.nav.klage.oppgave.repositories.UnassignedBehandlingWithInngaaendeDokument(
                b.id, b.fagsakId, b.arkivsaksnummer, b.created, d.id, d.created, r.journalpostId
            )
            from Behandling b, DokumentUnderArbeidAsHoveddokument d
            join d.brevmottakere bm
            left join d.dokarkivReferences r
            where d.behandlingId = b.id
            and b.ferdigstilling is null
            and b.feilregistrering is null
            and b.tildeling.saksbehandlerident is null
            and b.type in :types
            and d.dokumentType = :annenInngaaendePost
            and bm.identifikator = :organisasjonsnummerTrygderetten
            and not exists (
                select h.id
                from b.tildelingHistorikk h
                where h.saksbehandlerident is not null
                and h.tidspunkt >= d.created
            )
            and not exists (
                select h.id
                from b.tildelingHistorikk h
                where h.saksbehandlerident is not null
                and h.tidspunkt = (
                    select max(h2.tidspunkt)
                    from b.tildelingHistorikk h2
                    where h2.tidspunkt < d.created
                )
            )
        """,
    )
    fun findNotAssignedAfterAnnenInngaaendePostFraTrygderetten(
        organisasjonsnummerTrygderetten: String,
        types: List<Type> = trygderettenTypes,
        annenInngaaendePost: DokumentType = DokumentType.ANNEN_INNGAAENDE_POST,
    ): List<UnassignedBehandlingWithInngaaendeDokument>

    fun findByTildelingEnhetAndFerdigstillingIsNullAndFeilregistreringIsNull(enhet: String): List<Behandling>

    fun findByTildelingIsNotNullAndFerdigstillingIsNullAndFeilregistreringIsNull(): List<Behandling>

    fun findByIdAndFerdigstillingAvsluttetIsNotNull(id: UUID): Behandling?

    fun findBySakenGjelderPartIdValueAndFerdigstillingIsNullAndFeilregistreringIsNull(partIdValue: String): List<Behandling>

    fun findBySakenGjelderPartIdValueAndFeilregistreringIsNull(partIdValue: String): List<Behandling>

    fun findBySakenGjelderPartIdValue(partIdValue: String): List<Behandling>

    fun findByFagsakId(fagsakId: String): List<Behandling>

    @EntityGraph("Behandling.commonProperties")
    @Query("select b from Behandling b where b.id = :id")
    fun findByIdEager(id: UUID): Behandling

    @EntityGraph(attributePaths = ["hjemler"])
    @Query(
        """
            SELECT b
            FROM Behandling b
            WHERE b.ferdigstilling.avsluttet IS NOT null
            AND b.sakenGjelder.partId.value = :partIdValue
            AND b.utfall NOT IN :utfallWithoutAnkemulighet
            AND b.type NOT IN :excludedTypes
        """,
    )
    fun getOmgjoeringskravmuligheter(
        partIdValue: String,
        utfallWithoutAnkemulighet: List<Utfall> =
            listOf(
                Utfall.INNSTILLING_AVVIST,
                Utfall.INNSTILLING_STADFESTELSE,
                Utfall.INNSTILLING_GJENOPPTAS_IKKE,
                Utfall.INNSTILLING_GJENOPPTAS_KAS_VEDTAK_STADFESTES,
            ),
        excludedTypes: List<Type> =
            listOf(
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
            ),
    ): List<Behandling>

    @EntityGraph(attributePaths = ["hjemler"])
    @Query(
        """
            SELECT b
            FROM Behandling b
            WHERE b.ferdigstilling.avsluttet IS NOT null
            AND b.sakenGjelder.partId.value = :partIdValue
            AND b.type IN :includedTypes
        """,
    )
    fun getGjenopptaksmuligheter(
        partIdValue: String,
        includedTypes: List<Type> =
            listOf(
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
            ),
    ): List<Behandling>

    @EntityGraph(attributePaths = ["hjemler"])
    @Query(
        """
            SELECT b
            FROM Behandling b
            WHERE b.ferdigstilling.avsluttet IS NOT null
            AND (b.fagsystem NOT IN :excludedFagsystems OR b.ytelse IN :ytelserExemptFromFagsystemExclusion)
            AND b.sakenGjelder.partId.value = :partIdValue
            AND b.utfall NOT IN :utfallWithoutAnkemulighet
            AND b.type NOT IN :excludedTypes
        """,
    )
    fun getAnkemuligheter(
        partIdValue: String,
        excludedFagsystems: List<Fagsystem>,
        ytelserExemptFromFagsystemExclusion: List<Ytelse>,
        utfallWithoutAnkemulighet: List<Utfall>,
        excludedTypes: List<Type>,
    ): List<Behandling>

    @EntityGraph(attributePaths = ["hjemler"])
    @Query(
        """
            SELECT b
            FROM Behandling b
            WHERE b.ferdigstilling.avsluttet IS NOT null
            AND b.fagsystem = :infotrygdFagsystem
            AND b.sakenGjelder.partId.value = :partIdValue
            AND b.type IN :includedTypes
            AND b.ytelse IN :ytelseList
        """,
    )
    fun getAnkeMuligheterBasedOnInfotrygd(
        partIdValue: String,
        infotrygdFagsystem: Fagsystem = Fagsystem.IT01,
        includedTypes: List<Type> =
            listOf(
                Type.KLAGE,
            ),
        ytelseList: List<Ytelse>,
    ): List<Behandling>

    fun findByTilbakekrevingIsFalse(): List<Behandling>

    @Query("select b.id from Behandling b order by b.id")
    fun findAllIdsForKaptein(): List<UUID>

    @Query(
        """
            select b
            from Behandling b
            left join fetch b.hjemler h
            left join fetch b.registreringshjemler rh
            where b.id in :ids
            order by b.id
        """,
    )
    fun findAllForKapteinByIds(ids: Collection<UUID>): List<Behandling>

    @QueryHints(QueryHint(name = HINT_FETCH_SIZE, value = "2000"))
    @Query(
        """
            select b
            from Behandling b
            where b.feilregistrering is null
        """,
    )
    fun findAllForAdminStreamed(): Stream<Behandling>

    fun findAllByTypeIn(types: List<Type>): List<Behandling>

    @EntityGraph("Behandling.oppgaveProperties")
    @Query("select b from Behandling b where b.id = :id")
    fun findByIdForOppgave(id: UUID): Behandling

    @EntityGraph("Behandling.kapteinProperties")
    @Query("select b from Behandling b where b.id = :id")
    fun findByIdForKaptein(id: UUID): Behandling

    fun findByPreviousBehandlingIdAndFeilregistreringIsNull(previousBehandlingId: UUID): List<Behandling>

    @Query(
        """
            SELECT DISTINCT b.sakenGjelder.partId.value
            FROM Behandling b
        """,
    )
    fun findDistinctSakenGjelderPersonValues(): Set<String>
}
