package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.OppgavestyringLedigeOppgaverQueryParams
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.api.view.TildelteOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.TildelteOppgaverQueryParams
import no.nav.klage.search.service.OppgaveListe
import no.nav.klage.search.service.OppgaveSearchComparisonService
import no.nav.klage.search.service.OppgavestyringService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Oppgave lists across saksbehandlere for enhet, KROL, Trygderetten and anketeamet. */
@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
@Suppress("TooManyFunctions")
class SearchOppgavestyringController(
    private val oppgavestyringService: OppgavestyringService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallene i hvert endepunkt.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @Operation(summary = "Enhetens tildelte uferdige oppgaver", description = "Krever KABAL_INNSYN_EGEN_ENHET.")
    @GetMapping("/enhet/{enhetId}/oppgaver/tildelte/uferdige", produces = ["application/json"])
    fun getEnhetensUferdigeOppgaver(
        @PathVariable enhetId: String,
        queryParams: TildelteOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getEnhetensUferdigeOppgaver.name, logger = logger)
        requireEnhet(enhetId)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchEnhetensUferdigeOppgaver(enhet = enhetId, queryParams = queryParams),
            liste = OppgaveListe.ENHET_UFERDIGE,
            path = "/enhet/$enhetId/oppgaver/tildelte/uferdige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Enhetens oppgaver på vent", description = "Krever KABAL_INNSYN_EGEN_ENHET.")
    @GetMapping("/enhet/{enhetId}/oppgaver/tildelte/paavent", produces = ["application/json"])
    fun getEnhetensOppgaverPaaVent(
        @PathVariable enhetId: String,
        queryParams: TildelteOppgaverPaaVentQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getEnhetensOppgaverPaaVent.name, logger = logger)
        requireEnhet(enhetId)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchEnhetensOppgaverPaaVent(enhet = enhetId, queryParams = queryParams),
            liste = OppgaveListe.ENHET_PAA_VENT,
            path = "/enhet/$enhetId/oppgaver/tildelte/paavent",
            request = request,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Uferdige oppgaver tildelt en ROL", description = "Krever KABAL_KROL.")
    @GetMapping("/kroloppgaver/tildelte/uferdige", produces = ["application/json"])
    fun getKrolsUferdigeOppgaver(
        queryParams: RolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getKrolsUferdigeOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchKrolsUferdigeOppgaver(queryParams),
            liste = OppgaveListe.KROL_UFERDIGE,
            path = "/kroloppgaver/tildelte/uferdige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Oppgaver returnert fra en ROL", description = "Krever KABAL_KROL.")
    @GetMapping("/kroloppgaver/tildelte/returnerte", produces = ["application/json"])
    fun getKrolsReturnerteOppgaver(
        queryParams: ReturnerteRolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getKrolsReturnerteOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchKrolsReturnerteOppgaver(queryParams),
            liste = OppgaveListe.KROL_RETURNERTE,
            path = "/kroloppgaver/tildelte/returnerte",
            request = request,
            sortering = queryParams.sortering ?: Sortering.RETURNERT_FRA_ROL,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Tildelte oppgaver, som standard i Trygderetten", description = "Krever KABAL_OPPGAVESTYRING_ALLE_ENHETER.")
    @GetMapping("/oppgaver-i-tr/tildelte", produces = ["application/json"])
    fun getTildelteOppgaverITR(
        queryParams: TildelteOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getTildelteOppgaverITR.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchTildelteOppgaverITR(queryParams),
            liste = OppgaveListe.TR_TILDELTE,
            path = "/oppgaver-i-tr/tildelte",
            request = request,
            sortering = queryParams.sortering ?: Sortering.ALDER,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Ledige oppgaver, som standard i Trygderetten", description = "Krever KABAL_OPPGAVESTYRING_ALLE_ENHETER.")
    @GetMapping("/oppgaver-i-tr/ledige", produces = ["application/json"])
    fun getLedigeOppgaverITR(
        queryParams: OppgavestyringLedigeOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getLedigeOppgaverITR.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchLedigeOppgaverITR(queryParams),
            liste = OppgaveListe.TR_LEDIGE,
            path = "/oppgaver-i-tr/ledige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.ALDER,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Oppgaver på vent, som standard i Trygderetten", description = "Krever KABAL_OPPGAVESTYRING_ALLE_ENHETER.")
    @GetMapping("/oppgaver-i-tr/paa-vent", produces = ["application/json"])
    fun getOppgaverPaaVentITR(
        queryParams: TildelteOppgaverPaaVentQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getOppgaverPaaVentITR.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchOppgaverPaaVentITR(queryParams),
            liste = OppgaveListe.TR_PAA_VENT,
            path = "/oppgaver-i-tr/paa-vent",
            request = request,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Anketeamets ledige oppgaver", description = "Krever KABAL_OPPGAVESTYRING_ANKETEAM.")
    @GetMapping("/anketeam/oppgaver/ledige", produces = ["application/json"])
    fun getAnketeamLedigeOppgaver(
        queryParams: OppgavestyringLedigeOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getAnketeamLedigeOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchAnketeamLedigeOppgaver(queryParams),
            liste = OppgaveListe.ANKETEAM_LEDIGE,
            path = "/anketeam/oppgaver/ledige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Anketeamets tildelte uferdige oppgaver", description = "Krever KABAL_OPPGAVESTYRING_ANKETEAM.")
    @GetMapping("/anketeam/oppgaver/tildelte/uferdige", produces = ["application/json"])
    fun getAnketeamUferdigeOppgaver(
        queryParams: TildelteOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getAnketeamUferdigeOppgaver.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchAnketeamUferdigeOppgaver(queryParams),
            liste = OppgaveListe.ANKETEAM_UFERDIGE,
            path = "/anketeam/oppgaver/tildelte/uferdige",
            request = request,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Anketeamets oppgaver på vent", description = "Krever KABAL_OPPGAVESTYRING_ANKETEAM.")
    @GetMapping("/anketeam/oppgaver/tildelte/paavent", produces = ["application/json"])
    fun getAnketeamOppgaverPaaVent(
        queryParams: TildelteOppgaverPaaVentQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getAnketeamOppgaverPaaVent.name, logger = logger)
        return oppgaveSearchComparisonService.compared(
            search = oppgavestyringService.searchAnketeamOppgaverPaaVent(queryParams),
            liste = OppgaveListe.ANKETEAM_PAA_VENT,
            path = "/anketeam/oppgaver/tildelte/paavent",
            request = request,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }
}
