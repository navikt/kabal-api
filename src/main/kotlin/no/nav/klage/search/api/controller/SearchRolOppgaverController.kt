package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.service.OppgaveListe
import no.nav.klage.search.service.OppgaveSearchComparisonService
import no.nav.klage.search.service.RolOppgaverService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** The logged-in ROL's oppgaver. */
@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
class SearchRolOppgaverController(
    private val rolOppgaverService: RolOppgaverService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallene i hvert endepunkt.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @Operation(summary = "Ledige ROL-oppgaver", description = "Sendt til ROL, men ikke tildelt en ROL.")
    @GetMapping("/roloppgaver/ledige", produces = ["application/json"])
    fun getLedigeRolOppgaver(
        queryParams: RolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getLedigeRolOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = rolOppgaverService.searchLedigeRolOppgaver(queryParams),
            liste = OppgaveListe.ROL_LEDIGE,
            path = "/roloppgaver/ledige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Uferdige ROL-oppgaver for innlogget ROL")
    @GetMapping("/roloppgaver/uferdige", produces = ["application/json"])
    fun getUferdigeRolOppgaver(
        queryParams: RolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getUferdigeRolOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = rolOppgaverService.searchUferdigeRolOppgaver(queryParams),
            liste = OppgaveListe.ROL_UFERDIGE,
            path = "/roloppgaver/uferdige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Oppgaver innlogget ROL har returnert")
    @GetMapping("/roloppgaver/returnerte", produces = ["application/json"])
    fun getReturnerteRolOppgaver(
        queryParams: ReturnerteRolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getReturnerteRolOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = rolOppgaverService.searchReturnerteRolOppgaver(queryParams),
            liste = OppgaveListe.ROL_RETURNERTE,
            path = "/roloppgaver/returnerte",
            request = request,
            sortering = queryParams.sortering ?: Sortering.RETURNERT_FRA_ROL,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }
}
