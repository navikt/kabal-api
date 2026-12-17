package no.nav.klage.search.service

import no.nav.klage.oppgave.domain.AuditLogEvent
import no.nav.klage.oppgave.util.AuditLogger
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.OppgaverOmPersonResponse
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.OppgaveSearchRepository
import no.nav.klage.search.repositories.haveSakenGjelderPerson
import org.springframework.stereotype.Service

/**
 * Every behandling about a person that the saksbehandler may see, grouped by status.
 * Replaces POST /search/oppgaver in kabal-search, and writes the same audit log entry.
 * Each search is audit logged once: by kabal-search while it answers the comparison, otherwise here.
 */
@Service
class OppgaverForPersonService(
    private val oppgaveSearchSupport: OppgaveSearchSupport,
    private val oppgaveSearchRepository: OppgaveSearchRepository,
    private val auditLogger: AuditLogger,
    private val tokenUtil: TokenUtil,
    // TODO(kabal-search-sammenligning): fjern.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
) {
    companion object {
        const val MAX_RESULTS = 500
        private val FNR_REGEX = Regex("^\\d{11}$")
    }

    data class Result(
        val response: OppgaverOmPersonResponse,
        // TODO(kabal-search-sammenligning): trengs bare til sammenligningen.
        val search: OppgaveSearch,
    )

    /** Throws IllegalArgumentException (400) unless [fnr] is eleven digits. */
    fun searchOppgaverForPerson(fnr: String): Result {
        require(fnr.matches(FNR_REGEX)) { "Ugyldig fødselsnummer eller D-nummer" }
        val liste = OppgaveListe.OPPGAVER_OM_PERSON
        val result =
            oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
                val accessRights =
                    oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                        oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                    }
                val search =
                    oppgaveSearchSupport.search(
                        liste = liste,
                        criteria = mapOf("saken gjelder personen" to haveSakenGjelderPerson(fnr)),
                        accessRights = accessRights,
                        sortering = Sortering.MOTTATT,
                        rekkefoelge = Rekkefoelge.SYNKENDE,
                        limit = MAX_RESULTS,
                    )
                val statuses =
                    oppgaveSearchSupport.timed(liste = liste, step = "status") {
                        oppgaveSearchRepository.findStatuses(search.response.behandlinger)
                    }
                val ikkeFeilregistrerte = statuses.filter { it.feilregistrert == null }
                Result(
                    response =
                        OppgaverOmPersonResponse(
                            aapneBehandlinger =
                                ikkeFeilregistrerte.filter { it.avsluttetAvSaksbehandler == null && !it.sattPaaVent }.map { it.id },
                            avsluttedeBehandlinger =
                                ikkeFeilregistrerte
                                    .filter { it.avsluttetAvSaksbehandler != null }
                                    .sortedByDescending { it.avsluttetAvSaksbehandler }
                                    .map { it.id },
                            feilregistrerteBehandlinger =
                                statuses.filter { it.feilregistrert != null }.sortedByDescending { it.feilregistrert }.map { it.id },
                            paaVentBehandlinger =
                                ikkeFeilregistrerte.filter { it.avsluttetAvSaksbehandler == null && it.sattPaaVent }.map { it.id },
                        ),
                    search = search,
                )
            }

        // TODO(kabal-search-sammenligning): fjern sammenligningen og if-en, slik at kabal-api alltid auditlogger.
        val auditLoggedByKabalSearch = oppgaveSearchComparisonService.compareOppgaverOmPerson(fnr = fnr, result = result)
        if (!auditLoggedByKabalSearch) {
            auditLog(fnr)
        }
        return result
    }

    private fun auditLog(fnr: String) {
        auditLogger.log(
            AuditLogEvent(
                navIdent = tokenUtil.getIdent(),
                personFnr = fnr,
                message = "Hentet behandlingsoversikt for person.",
            ),
        )
    }
}
