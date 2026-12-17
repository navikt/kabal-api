package no.nav.klage.search.service

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.HelperStatus
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.AccessRights
import no.nav.klage.search.repositories.IdentField
import no.nav.klage.search.repositories.OppgaveSearchRepository
import no.nav.klage.search.repositories.SortField
import no.nav.klage.search.repositories.SortOrder
import no.nav.klage.search.repositories.beAssignedToROL
import no.nav.klage.search.repositories.beAssignedToROLOtherThan
import no.nav.klage.search.repositories.beFeilregistrert
import no.nav.klage.search.repositories.beSentToMedunderskriver
import no.nav.klage.search.repositories.beSentToROL
import no.nav.klage.search.repositories.beTildeltMedunderskriver
import no.nav.klage.search.repositories.beVisibleFor
import no.nav.klage.search.repositories.haveAnyHjemmelIn
import no.nav.klage.search.repositories.haveFristBetween
import no.nav.klage.search.repositories.haveMedunderskriverFlowState
import no.nav.klage.search.repositories.haveMedunderskriverOtherThan
import no.nav.klage.search.repositories.haveMissingPersonProtection
import no.nav.klage.search.repositories.haveRolFlowState
import no.nav.klage.search.repositories.haveTypeIn
import no.nav.klage.search.repositories.haveVarsletFristBetween
import no.nav.klage.search.repositories.haveYtelseIn
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Component
import java.time.LocalDate

/**
 * An oppgave list moved from kabal-search. Durations per step are published as the timer [metric] with the tag steg,
 * hits as [metric].treff, and hidden behandlinger as [metric].mangler_person_protection.
 */
enum class OppgaveListe(
    val metric: String,
    val label: String,
) {
    LEDIGE(metric = "search.ledige_oppgaver", label = "Ledige oppgaver"),
    UFERDIGE(metric = "search.uferdige_oppgaver", label = "Uferdige oppgaver"),
    PAA_VENT(metric = "search.oppgaver_paa_vent", label = "Oppgaver på vent"),
    UTGAATTE_FRISTER(metric = "search.utgaatte_frister", label = "Ledige oppgaver med utgått frist"),
    ENHET_UFERDIGE(metric = "search.enhet_uferdige", label = "Enhetens uferdige oppgaver"),
    ENHET_PAA_VENT(metric = "search.enhet_paa_vent", label = "Enhetens oppgaver på vent"),
    ROL_LEDIGE(metric = "search.rol_ledige", label = "Ledige ROL-oppgaver"),
    ROL_UFERDIGE(metric = "search.rol_uferdige", label = "Uferdige ROL-oppgaver"),
    ROL_RETURNERTE(metric = "search.rol_returnerte", label = "Returnerte ROL-oppgaver"),
    KROL_UFERDIGE(metric = "search.krol_uferdige", label = "Uferdige KROL-oppgaver"),
    KROL_RETURNERTE(metric = "search.krol_returnerte", label = "Returnerte KROL-oppgaver"),
    TR_TILDELTE(metric = "search.tr_tildelte", label = "Tildelte oppgaver i Trygderetten"),
    TR_LEDIGE(metric = "search.tr_ledige", label = "Ledige oppgaver i Trygderetten"),
    TR_PAA_VENT(metric = "search.tr_paa_vent", label = "Oppgaver i Trygderetten på vent"),
    ANKETEAM_LEDIGE(metric = "search.anketeam_ledige", label = "Anketeamets ledige oppgaver"),
    ANKETEAM_UFERDIGE(metric = "search.anketeam_uferdige", label = "Anketeamets uferdige oppgaver"),
    ANKETEAM_PAA_VENT(metric = "search.anketeam_paa_vent", label = "Anketeamets oppgaver på vent"),
    OPPGAVER_OM_PERSON(metric = "search.oppgaver_om_person", label = "Oppgaver om person"),
    SAKSBEHANDLERE_I_ENHET(metric = "search.saksbehandlere_i_enhet", label = "Saksbehandlere i enhet"),
    MEDUNDERSKRIVERE_I_ENHET(metric = "search.medunderskrivere_i_enhet", label = "Medunderskrivere i enhet"),
    ROL_LISTE(metric = "search.rol_liste", label = "ROL-liste"),
}

data class OppgaveSearch(
    val response: BehandlingerListResponse,
    // TODO(kabal-search-sammenligning): criteria, emptyBecauseOfInnstillinger og sortField trengs bare til sammenligningen.
    // Uten den kan søkene returnere BehandlingerListResponse direkte.
    val criteria: Map<String, Specification<Behandling>>,
    val emptyBecauseOfInnstillinger: Boolean,
    val sortField: SortField,
)

/** What the oppgave searches share: access rights, the query with access applied, and metrics. */
@Component
class OppgaveSearchSupport(
    private val klageLookupGateway: KlageLookupGateway,
    private val tokenUtil: TokenUtil,
    private val oppgaveSearchRepository: OppgaveSearchRepository,
    private val meterRegistry: MeterRegistry,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        const val MAX_RESULTS = 9999
        const val MAX_LOGGED_BEHANDLING_IDS = 20
        private const val STEP_TAG = "steg"
    }

    /**
     * Throws when klage-lookup is down, so the caller gets 5xx instead of a filtered list.
     * With [requiredGroup], throws [MissingTilgangException] (403) when the saksbehandler is not in it.
     */
    fun getAccessRightsForInnloggetSaksbehandler(requiredGroup: AzureGroup? = null): AccessRights {
        val navIdent = tokenUtil.getIdent()
        val groups = klageLookupGateway.getGroupsForGivenNavIdent(navIdent = navIdent).groups
        if (requiredGroup != null && requiredGroup !in groups) {
            throw MissingTilgangException("$navIdent mangler tilgang til $requiredGroup")
        }
        return AccessRights(
            egenAnsatt = AzureGroup.EGEN_ANSATT in groups,
            fortrolig = AzureGroup.FORTROLIG in groups,
            strengtFortrolig = AzureGroup.STRENGT_FORTROLIG in groups,
        )
    }

    /** Runs [criteria] with access applied, and reports behandlinger hidden because of missing person_protection. */
    fun search(
        liste: OppgaveListe,
        criteria: Map<String, Specification<Behandling>>,
        accessRights: AccessRights,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
        limit: Int = MAX_RESULTS,
    ): OppgaveSearch {
        val baseSpecification = Specification.allOf(criteria.values)
        val specification = baseSpecification.and(beVisibleFor(accessRights))
        val sortField = sortering.toSortField()

        val ids =
            timed(liste = liste, step = "sql") {
                oppgaveSearchRepository.findIds(
                    specification = specification,
                    sortField = sortField,
                    sortOrder = toSortOrder(sortering = sortering, rekkefoelge = rekkefoelge),
                    limit = limit,
                )
            }
        val total =
            if (ids.size < limit) {
                ids.size
            } else {
                timed(liste = liste, step = "sql_count") { oppgaveSearchRepository.count(specification).toInt() }
            }

        timed(liste = liste, step = "mangler_beskyttelse") {
            reportMissingPersonProtection(liste = liste, baseSpecification = baseSpecification)
        }

        recordHits(liste = liste, hits = total)
        return OppgaveSearch(
            response = BehandlingerListResponse(antallTreffTotalt = total, behandlinger = ids),
            criteria = criteria + accessCriteria(accessRights),
            emptyBecauseOfInnstillinger = false,
            sortField = sortField,
        )
    }

    /** The idents a dropdown lists, from the behandlinger that match [criteria] and that the saksbehandler may see. */
    fun findDistinctIdents(
        liste: OppgaveListe,
        criteria: Map<String, Specification<Behandling>>,
        accessRights: AccessRights,
        identField: IdentField,
    ): Set<String> {
        val idents =
            timed(liste = liste, step = "sql") {
                oppgaveSearchRepository.findDistinctIdents(
                    specification = Specification.allOf(criteria.values).and(beVisibleFor(accessRights)),
                    identField = identField,
                )
            }
        recordHits(liste = liste, hits = idents.size)
        return idents
    }

    /** An empty search, for when the query has nothing in common with what the saksbehandler may see. */
    fun emptySearch(
        liste: OppgaveListe,
        sortering: Sortering?,
    ): OppgaveSearch {
        recordHits(liste = liste, hits = 0)
        return OppgaveSearch(
            response = BehandlingerListResponse(antallTreffTotalt = 0, behandlinger = emptyList()),
            criteria = emptyMap(),
            emptyBecauseOfInnstillinger = true,
            sortField = sortering.toSortField(),
        )
    }

    fun count(
        liste: OppgaveListe,
        criteria: Map<String, Specification<Behandling>>,
        accessRights: AccessRights,
    ): Int {
        val total =
            timed(liste = liste, step = "sql_count") {
                oppgaveSearchRepository.count(Specification.allOf(criteria.values).and(beVisibleFor(accessRights))).toInt()
            }
        recordHits(liste = liste, hits = total)
        return total
    }

    /** Named like the criteria, so the comparison with kabal-search can say which one a behandling fails. */
    fun accessCriteria(accessRights: AccessRights): Map<String, Specification<Behandling>> =
        mapOf(
            "har person_protection" to Specification.not(haveMissingPersonProtection()),
            "tilgang" to beVisibleFor(accessRights),
        )

    fun recordHits(
        liste: OppgaveListe,
        hits: Int,
    ) {
        DistributionSummary
            .builder("${liste.metric}.treff")
            .description("Antall treff per søk: ${liste.label}")
            .publishPercentileHistogram()
            .register(meterRegistry)
            .record(hits.toDouble())
    }

    fun <T> timed(
        liste: OppgaveListe,
        step: String,
        block: () -> T,
    ): T =
        Timer
            .builder(liste.metric)
            .tag(STEP_TAG, step)
            .publishPercentileHistogram()
            .register(meterRegistry)
            .recordCallable(block)!!

    /**
     * Behandlinger with a person missing from person_protection are hidden for everyone.
     * Logged as error so they can be backfilled. Only behandling IDs are logged.
     */
    private fun reportMissingPersonProtection(
        liste: OppgaveListe,
        baseSpecification: Specification<Behandling>,
    ) {
        val missingSpecification = baseSpecification.and(haveMissingPersonProtection())
        val missingIds =
            oppgaveSearchRepository.findIds(
                specification = missingSpecification,
                sortField = SortField.FRIST,
                sortOrder = SortOrder.ASC,
                limit = MAX_LOGGED_BEHANDLING_IDS + 1,
            )
        if (missingIds.isEmpty()) {
            return
        }
        val missingCount =
            if (missingIds.size <= MAX_LOGGED_BEHANDLING_IDS) {
                missingIds.size.toLong()
            } else {
                oppgaveSearchRepository.count(missingSpecification)
            }
        Counter
            .builder("${liste.metric}.mangler_person_protection")
            .description("Behandlinger som er skjult fordi en person mangler rad i person_protection: ${liste.label}")
            .register(meterRegistry)
            .increment(missingCount.toDouble())
        logger.error(
            "{}: {} behandlinger er skjult fordi en person mangler i person_protection. Første behandlingIds: {}",
            liste.label,
            missingCount,
            missingIds.take(MAX_LOGGED_BEHANDLING_IDS),
        )
    }
}

/**
 * Typer, ytelser and hjemler filter only when given, and frist and varslet frist default to an open range.
 * Behandlinger without frist or varslet frist are always included. Unknown ids are ignored.
 */
@Suppress("LongParameterList")
fun basicCriteria(
    typer: List<String>,
    ytelser: List<String>,
    hjemler: List<String>,
    fristFrom: LocalDate?,
    fristTo: LocalDate?,
    varsletFristFrom: LocalDate?,
    varsletFristTo: LocalDate?,
): Map<String, Specification<Behandling>> {
    val today = LocalDate.now()
    val openFrom = today.minusDays(LedigeOppgaverService.DAYS_IN_OPEN_RANGE)
    val openTo = today.plusDays(LedigeOppgaverService.DAYS_IN_OPEN_RANGE)

    return linkedMapOf<String, Specification<Behandling>>(
        "ikke feilregistrert" to Specification.not(beFeilregistrert()),
        "frist" to haveFristBetween(fristFom = fristFrom ?: openFrom, fristTom = fristTo ?: openTo),
        "varslet frist" to
            haveVarsletFristBetween(
                varsletFristFom = varsletFristFrom ?: openFrom,
                varsletFristTom = varsletFristTo ?: openTo,
            ),
    ).apply {
        if (typer.isNotEmpty()) {
            put("type", haveTypeIn(typer.toTyper()))
        }
        if (ytelser.isNotEmpty()) {
            put("ytelse", haveYtelseIn(ytelser.mapNotNull { id -> Ytelse.entries.find { it.id == id } }))
        }
        if (hjemler.isNotEmpty()) {
            put("valgt hjemmel", haveAnyHjemmelIn(hjemler.mapNotNull { id -> Hjemmel.entries.find { it.id == id } }))
        }
    }
}

fun List<String>.toTyper(): List<Type> = mapNotNull { id -> Type.entries.find { it.id == id } }

/**
 * [navIdent] is the saksbehandler the list is for. Lists for a whole enhet or team pass null, as kabal-search does.
 * Then MU and ROL match every behandling, and SENDT_TIL_MU and SENDT_TIL_ROL do not exclude anyone.
 */
fun HelperStatus.toSpecification(navIdent: String?): Specification<Behandling> =
    when (this) {
        HelperStatus.SENDT_TIL_MU -> {
            if (navIdent == null) beSentToMedunderskriver() else beSentToMedunderskriver().and(haveMedunderskriverOtherThan(navIdent))
        }

        HelperStatus.RETURNERT_FRA_MU -> {
            haveMedunderskriverFlowState(FlowState.RETURNED)
        }

        HelperStatus.RETURNERT_FRA_MU_MED_GODKJENNING -> {
            haveMedunderskriverFlowState(FlowState.RETURNED_APPROVED)
        }

        HelperStatus.RETURNERT_FRA_MU_UTEN_GODKJENNING -> {
            haveMedunderskriverFlowState(FlowState.RETURNED_NOT_APPROVED)
        }

        HelperStatus.MU -> {
            if (navIdent == null) matchAll() else beTildeltMedunderskriver(navIdent)
        }

        HelperStatus.SENDT_TIL_FELLES_ROL_KOE -> {
            beSentToROL().and(Specification.not(beAssignedToROL()))
        }

        HelperStatus.SENDT_TIL_ROL -> {
            if (navIdent == null) beSentToROL().and(beAssignedToROL()) else beSentToROL().and(beAssignedToROLOtherThan(navIdent))
        }

        HelperStatus.RETURNERT_FRA_ROL -> {
            haveRolFlowState(FlowState.RETURNED)
        }

        HelperStatus.ROL -> {
            if (navIdent == null) matchAll() else beSentToROL().and(beAssignedToROL(navIdent))
        }
    }

/** Any of [statuses], or nothing when the list is empty. */
fun helperStatusCriteria(
    statuses: List<HelperStatus>,
    navIdent: String?,
): Map<String, Specification<Behandling>> =
    if (statuses.isEmpty()) {
        emptyMap()
    } else {
        mapOf("hjelperstatus" to Specification.anyOf(statuses.map { it.toSpecification(navIdent) }))
    }

private fun matchAll(): Specification<Behandling> = Specification { _, _, builder -> builder.conjunction() }

fun Sortering?.toSortField(): SortField =
    when (this) {
        Sortering.MOTTATT -> SortField.MOTTATT
        Sortering.ALDER -> SortField.ALDER
        Sortering.PAA_VENT_FROM -> SortField.PAA_VENT_FROM
        Sortering.PAA_VENT_TO -> SortField.PAA_VENT_TO
        Sortering.AVSLUTTET_AV_SAKSBEHANDLER -> SortField.AVSLUTTET_AV_SAKSBEHANDLER
        Sortering.RETURNERT_FRA_ROL -> SortField.RETURNERT_FRA_ROL
        Sortering.VARSLET_FRIST -> SortField.VARSLET_FRIST
        Sortering.SENDT_TIL_TRYGDERETTEN -> SortField.SENDT_TIL_TRYGDERETTEN
        Sortering.FRIST, null -> SortField.FRIST
    }

/** Alder sorts on the start date, so the oldest behandling comes first in descending order. */
private fun toSortOrder(
    sortering: Sortering?,
    rekkefoelge: Rekkefoelge?,
): SortOrder {
    val descending = rekkefoelge == Rekkefoelge.SYNKENDE
    val reversed = sortering == Sortering.ALDER
    return if (descending != reversed) SortOrder.DESC else SortOrder.ASC
}
