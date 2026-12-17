package no.nav.klage.search.service

import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.HelperStatus
import no.nav.klage.search.api.view.MineOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.MineUferdigeOppgaverQueryParams
import no.nav.klage.search.repositories.beAssignedToROL
import no.nav.klage.search.repositories.beAssignedToROLOtherThan
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beFeilregistrert
import no.nav.klage.search.repositories.beSattPaaVent
import no.nav.klage.search.repositories.beSentToMedunderskriver
import no.nav.klage.search.repositories.beSentToROL
import no.nav.klage.search.repositories.beTildeltMedunderskriver
import no.nav.klage.search.repositories.beTildeltSaksbehandlerOrMedunderskriver
import no.nav.klage.search.repositories.haveAnyHjemmelIn
import no.nav.klage.search.repositories.haveFristBetween
import no.nav.klage.search.repositories.haveMedunderskriverFlowState
import no.nav.klage.search.repositories.haveMedunderskriverOtherThan
import no.nav.klage.search.repositories.haveRolFlowState
import no.nav.klage.search.repositories.haveSattPaaVentReasonIn
import no.nav.klage.search.repositories.haveTypeIn
import no.nav.klage.search.repositories.haveVarsletFristBetween
import no.nav.klage.search.repositories.haveYtelseIn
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
                    listOfNotNull(
                        "ikke satt på vent" to Specification.not(beSattPaaVent()),
                        queryParams.helperStatusList.takeIf { it.isNotEmpty() }?.let { statuses ->
                            "hjelperstatus" to Specification.anyOf(statuses.map { it.toSpecification(navIdent) })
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
    private fun mineOppgaverCriteria(
        navIdent: String,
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
            "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
            "tildelt saksbehandler eller medunderskriver" to beTildeltSaksbehandlerOrMedunderskriver(navIdent),
            "ikke feilregistrert" to Specification.not(beFeilregistrert()),
            "frist" to haveFristBetween(fristFom = fristFrom ?: openFrom, fristTom = fristTo ?: openTo),
            "varslet frist" to
                haveVarsletFristBetween(
                    varsletFristFom = varsletFristFrom ?: openFrom,
                    varsletFristTom = varsletFristTo ?: openTo,
                ),
        ).apply {
            if (typer.isNotEmpty()) {
                put("type", haveTypeIn(typer.mapNotNull { id -> Type.entries.find { it.id == id } }))
            }
            if (ytelser.isNotEmpty()) {
                put("ytelse", haveYtelseIn(ytelser.mapNotNull { id -> Ytelse.entries.find { it.id == id } }))
            }
            if (hjemler.isNotEmpty()) {
                put("valgt hjemmel", haveAnyHjemmelIn(hjemler.mapNotNull { id -> Hjemmel.entries.find { it.id == id } }))
            }
        }
    }

    private fun HelperStatus.toSpecification(navIdent: String): Specification<Behandling> =
        when (this) {
            HelperStatus.SENDT_TIL_MU -> beSentToMedunderskriver().and(haveMedunderskriverOtherThan(navIdent))
            HelperStatus.RETURNERT_FRA_MU -> haveMedunderskriverFlowState(FlowState.RETURNED)
            HelperStatus.RETURNERT_FRA_MU_MED_GODKJENNING -> haveMedunderskriverFlowState(FlowState.RETURNED_APPROVED)
            HelperStatus.RETURNERT_FRA_MU_UTEN_GODKJENNING -> haveMedunderskriverFlowState(FlowState.RETURNED_NOT_APPROVED)
            HelperStatus.MU -> beTildeltMedunderskriver(navIdent)
            HelperStatus.SENDT_TIL_FELLES_ROL_KOE -> beSentToROL().and(Specification.not(beAssignedToROL()))
            HelperStatus.SENDT_TIL_ROL -> beSentToROL().and(beAssignedToROLOtherThan(navIdent))
            HelperStatus.RETURNERT_FRA_ROL -> haveRolFlowState(FlowState.RETURNED)
            HelperStatus.ROL -> beSentToROL().and(beAssignedToROL(navIdent))
        }
}
