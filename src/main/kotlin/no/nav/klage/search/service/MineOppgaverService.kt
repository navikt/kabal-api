package no.nav.klage.search.service

import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.MineOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.MineUferdigeOppgaverQueryParams
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beSattPaaVent
import no.nav.klage.search.repositories.beTildeltSaksbehandlerOrMedunderskriver
import no.nav.klage.search.repositories.haveSattPaaVentReasonIn
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import java.time.LocalDate

/**
 * The saksbehandler's own oppgaver, as saksbehandler or medunderskriver, straight from the kabal-api database.
 * Replaces /oppgaver/uferdige and /oppgaver/paavent in kabal-search.
 */
@Service
class MineOppgaverService(
    private val tokenUtil: TokenUtil,
    private val oppgaveSearchSupport: OppgaveSearchSupport,
) {
    fun searchUferdigeOppgaver(queryParams: MineUferdigeOppgaverQueryParams): OppgaveSearch {
        val liste = OppgaveListe.UFERDIGE
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val navIdent = tokenUtil.getIdent()
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }

            val criteria =
                mineOppgaverCriteria(
                    navIdent = navIdent,
                    typer = queryParams.typer,
                    ytelser = queryParams.ytelser,
                    hjemler = queryParams.hjemler,
                    fristFrom = queryParams.fristFrom,
                    fristTo = queryParams.fristTo,
                    varsletFristFrom = queryParams.varsletFristFrom,
                    varsletFristTo = queryParams.varsletFristTo,
                ) +
                    mapOf("ikke satt på vent" to Specification.not(beSattPaaVent())) +
                    helperStatusCriteria(statuses = queryParams.helperStatusList, navIdent = navIdent)

            oppgaveSearchSupport.search(
                liste = liste,
                criteria = criteria,
                accessRights = accessRights,
                sortering = queryParams.sortering,
                rekkefoelge = queryParams.rekkefoelge,
            )
        }
    }

    fun searchOppgaverPaaVent(queryParams: MineOppgaverPaaVentQueryParams): OppgaveSearch {
        val liste = OppgaveListe.PAA_VENT
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val navIdent = tokenUtil.getIdent()
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }

            val criteria =
                mineOppgaverCriteria(
                    navIdent = navIdent,
                    typer = queryParams.typer,
                    ytelser = queryParams.ytelser,
                    hjemler = queryParams.hjemler,
                    fristFrom = queryParams.fristFrom,
                    fristTo = queryParams.fristTo,
                    varsletFristFrom = queryParams.varsletFristFrom,
                    varsletFristTo = queryParams.varsletFristTo,
                ) +
                    listOfNotNull(
                        "satt på vent" to beSattPaaVent(),
                        queryParams.sattPaaVentReasonIds.takeIf { it.isNotEmpty() }?.let {
                            "grunn for å sette på vent" to haveSattPaaVentReasonIn(it)
                        },
                    )

            oppgaveSearchSupport.search(
                liste = liste,
                criteria = criteria,
                accessRights = accessRights,
                sortering = queryParams.sortering,
                rekkefoelge = queryParams.rekkefoelge,
            )
        }
    }

    /** Unlike ledige oppgaver, innstillinger do not apply, and typer, ytelser and hjemler only filter when given. */
    @Suppress("LongParameterList")
    private fun mineOppgaverCriteria(
        navIdent: String,
        typer: List<String>,
        ytelser: List<String>,
        hjemler: List<String>,
        fristFrom: LocalDate?,
        fristTo: LocalDate?,
        varsletFristFrom: LocalDate?,
        varsletFristTo: LocalDate?,
    ): Map<String, Specification<Behandling>> =
        linkedMapOf(
            "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
            "tildelt saksbehandler eller medunderskriver" to beTildeltSaksbehandlerOrMedunderskriver(navIdent),
        ) +
            basicCriteria(
                typer = typer,
                ytelser = ytelser,
                hjemler = hjemler,
                fristFrom = fristFrom,
                fristTo = fristTo,
                varsletFristFrom = varsletFristFrom,
                varsletFristTo = varsletFristTo,
            )
}
