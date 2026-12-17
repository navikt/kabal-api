package no.nav.klage.search.service

import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.beAssignedToROL
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beSentToROL
import no.nav.klage.search.repositories.beTildeltSaksbehandler
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service

/**
 * The ROL's oppgaver, straight from the kabal-api database. Replaces /roloppgaver/ledige, /roloppgaver/uferdige
 * and /roloppgaver/returnerte in kabal-search. Like there, no group is required.
 */
@Service
class RolOppgaverService(
    private val tokenUtil: TokenUtil,
    private val oppgaveSearchSupport: OppgaveSearchSupport,
) {
    /** Sent to ROL, but not assigned to anyone yet. */
    fun searchLedigeRolOppgaver(queryParams: RolOppgaverQueryParams): OppgaveSearch =
        search(liste = OppgaveListe.ROL_LEDIGE, sortering = queryParams.sortering ?: Sortering.FRIST, queryParams = queryParams) {
            rolCriteria(queryParams) +
                linkedMapOf(
                    "tildelt saksbehandler" to beTildeltSaksbehandler(),
                    "sendt til ROL" to beSentToROL(),
                    "ikke tildelt ROL" to Specification.not(beAssignedToROL()),
                )
        }

    fun searchUferdigeRolOppgaver(queryParams: RolOppgaverQueryParams): OppgaveSearch =
        search(liste = OppgaveListe.ROL_UFERDIGE, sortering = queryParams.sortering ?: Sortering.FRIST, queryParams = queryParams) {
            rolCriteria(queryParams) +
                linkedMapOf(
                    "sendt til ROL" to beSentToROL(),
                    "tildelt meg som ROL" to beAssignedToROL(it),
                )
        }

    fun searchReturnerteRolOppgaver(queryParams: ReturnerteRolOppgaverQueryParams): OppgaveSearch {
        val liste = OppgaveListe.ROL_RETURNERTE
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val navIdent = tokenUtil.getIdent()
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }
            oppgaveSearchSupport.search(
                liste = liste,
                criteria = returnerteRolCriteria(queryParams) + mapOf("tildelt meg som ROL" to beAssignedToROL(navIdent)),
                accessRights = accessRights,
                sortering = queryParams.sortering ?: Sortering.RETURNERT_FRA_ROL,
                rekkefoelge = queryParams.rekkefoelge,
            )
        }
    }

    private fun search(
        liste: OppgaveListe,
        sortering: Sortering,
        queryParams: RolOppgaverQueryParams,
        criteria: (navIdent: String) -> Map<String, Specification<Behandling>>,
    ): OppgaveSearch =
        oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val navIdent = tokenUtil.getIdent()
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }
            oppgaveSearchSupport.search(
                liste = liste,
                criteria = criteria(navIdent),
                accessRights = accessRights,
                sortering = sortering,
                rekkefoelge = queryParams.rekkefoelge,
            )
        }

    private fun rolCriteria(queryParams: RolOppgaverQueryParams): Map<String, Specification<Behandling>> =
        basicCriteria(
            typer = queryParams.typer,
            ytelser = queryParams.ytelser,
            hjemler = queryParams.hjemler,
            fristFrom = queryParams.fristFrom,
            fristTo = queryParams.fristTo,
            varsletFristFrom = queryParams.varsletFristFrom,
            varsletFristTo = queryParams.varsletFristTo,
        ) + mapOf("ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()))
}
