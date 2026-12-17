package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.MedunderskrivereListResponse
import no.nav.klage.search.api.view.OppgaverOmPersonResponse
import no.nav.klage.search.api.view.OppgavestyringLedigeOppgaverQueryParams
import no.nav.klage.search.api.view.ROLListResponse
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.SaksbehandlereListResponse
import no.nav.klage.search.api.view.SearchPersonByFnrInput
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.api.view.TildelteOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.TildelteOppgaverQueryParams
import no.nav.klage.search.service.OppgaveListe
import no.nav.klage.search.service.OppgaveSearch
import no.nav.klage.search.service.OppgaveSearchComparisonService
import no.nav.klage.search.service.OppgaverOmPersonService
import no.nav.klage.search.service.OppgavestyringService
import no.nav.klage.search.service.RolOppgaverService
import no.nav.klage.search.service.SaksbehandlerListeService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * The rest of the oppgave lists the frontend used from kabal-search, with the same paths under /search.
 * Each one is compared with kabal-search for now.
 */
@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
@Suppress("TooManyFunctions")
class SearchOppgavestyringController(
    private val oppgavestyringService: OppgavestyringService,
    private val rolOppgaverService: RolOppgaverService,
    private val oppgaverOmPersonService: OppgaverOmPersonService,
    private val saksbehandlerListeService: SaksbehandlerListeService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallene i hvert endepunkt.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        private val ENHET_REGEX = Regex("^\\d{4}$")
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
        return oppgavestyringService.searchEnhetensUferdigeOppgaver(enhet = enhetId, queryParams = queryParams).compared(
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
        return oppgavestyringService.searchEnhetensOppgaverPaaVent(enhet = enhetId, queryParams = queryParams).compared(
            liste = OppgaveListe.ENHET_PAA_VENT,
            path = "/enhet/$enhetId/oppgaver/tildelte/paavent",
            request = request,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(summary = "Ledige ROL-oppgaver", description = "Sendt til ROL, men ikke tildelt en ROL.")
    @GetMapping("/roloppgaver/ledige", produces = ["application/json"])
    fun getLedigeRolOppgaver(
        queryParams: RolOppgaverQueryParams,
        request: HttpServletRequest,
    ): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getLedigeRolOppgaver.name, logger = logger)
        return rolOppgaverService.searchLedigeRolOppgaver(queryParams).compared(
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
        return rolOppgaverService.searchUferdigeRolOppgaver(queryParams).compared(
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
        return rolOppgaverService.searchReturnerteRolOppgaver(queryParams).compared(
            liste = OppgaveListe.ROL_RETURNERTE,
            path = "/roloppgaver/returnerte",
            request = request,
            sortering = queryParams.sortering ?: Sortering.RETURNERT_FRA_ROL,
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
        return oppgavestyringService.searchKrolsUferdigeOppgaver(queryParams).compared(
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
        return oppgavestyringService.searchKrolsReturnerteOppgaver(queryParams).compared(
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
        return oppgavestyringService.searchTildelteOppgaverITR(queryParams).compared(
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
        return oppgavestyringService.searchLedigeOppgaverITR(queryParams).compared(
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
        return oppgavestyringService.searchOppgaverPaaVentITR(queryParams).compared(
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
        return oppgavestyringService.searchAnketeamLedigeOppgaver(queryParams).compared(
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
        return oppgavestyringService.searchAnketeamUferdigeOppgaver(queryParams).compared(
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
        return oppgavestyringService.searchAnketeamOppgaverPaaVent(queryParams).compared(
            liste = OppgaveListe.ANKETEAM_PAA_VENT,
            path = "/anketeam/oppgaver/tildelte/paavent",
            request = request,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        )
    }

    @Operation(
        summary = "Oppgaver som gjelder en person",
        description = "Alle behandlinger saksbehandler har tilgang til om personen, gruppert etter status. Skriver til auditloggen.",
    )
    @PostMapping("/oppgaver", produces = ["application/json"])
    fun getOppgaverOmPerson(
        @RequestBody input: SearchPersonByFnrInput,
    ): OppgaverOmPersonResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getOppgaverOmPerson.name, logger = logger)
        val result = oppgaverOmPersonService.searchOppgaverOmPerson(fnr = input.query)
        // TODO(kabal-search-sammenligning): fjern linjen. kabal-search skriver sin egen rad i auditloggen.
        oppgaveSearchComparisonService.compareOppgaverOmPerson(fnr = input.query, result = result)
        return result.response
    }

    @Operation(summary = "Saksbehandlere i egen enhet", description = "Fra åpne behandlinger og fra Entra ID.")
    @GetMapping("/enheter/{enhet}/saksbehandlere", produces = ["application/json"])
    fun getSaksbehandlereIEnhet(
        @PathVariable enhet: String,
    ): SaksbehandlereListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getSaksbehandlereIEnhet.name, logger = logger)
        requireEnhet(enhet)
        val saksbehandlere = saksbehandlerListeService.getSaksbehandlereIEnhet(enhet)
        // TODO(kabal-search-sammenligning): fjern linjen.
        oppgaveSearchComparisonService.compareSaksbehandlerListe(
            liste = OppgaveListe.SAKSBEHANDLERE_I_ENHET,
            path = "/enheter/$enhet/saksbehandlere",
            kabalApiListe = saksbehandlere,
        )
        return SaksbehandlereListResponse(saksbehandlere = saksbehandlere)
    }

    @Operation(summary = "Medunderskrivere i egen enhet", description = "Fra åpne behandlinger og fra Entra ID.")
    @GetMapping("/enheter/{enhet}/medunderskrivere", produces = ["application/json"])
    fun getMedunderskrivereIEnhet(
        @PathVariable enhet: String,
    ): MedunderskrivereListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getMedunderskrivereIEnhet.name, logger = logger)
        requireEnhet(enhet)
        val medunderskrivere = saksbehandlerListeService.getMedunderskrivereIEnhet(enhet)
        // TODO(kabal-search-sammenligning): fjern linjen.
        oppgaveSearchComparisonService.compareSaksbehandlerListe(
            liste = OppgaveListe.MEDUNDERSKRIVERE_I_ENHET,
            path = "/enheter/$enhet/medunderskrivere",
            kabalApiListe = medunderskrivere,
        )
        return MedunderskrivereListResponse(medunderskrivere = medunderskrivere)
    }

    @Operation(summary = "ROL", description = "Fra åpne behandlinger og fra Entra ID.")
    @GetMapping("/rol-list", produces = ["application/json"])
    fun getRolList(): ROLListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getRolList.name, logger = logger)
        val rolList = saksbehandlerListeService.getRolList()
        // TODO(kabal-search-sammenligning): fjern linjen.
        oppgaveSearchComparisonService.compareSaksbehandlerListe(
            liste = OppgaveListe.ROL_LISTE,
            path = "/rol-list",
            kabalApiListe = rolList,
        )
        return ROLListResponse(rolList = rolList)
    }

    /** Throws IllegalArgumentException (400), so the path variable never reaches a query or another service unchecked. */
    private fun requireEnhet(enhet: String) {
        require(enhet.matches(ENHET_REGEX)) { "Ugyldig enhet" }
    }

    // TODO(kabal-search-sammenligning): erstatt med .response i hvert endepunkt, og fjern request-parameteren.
    private fun OppgaveSearch.compared(
        liste: OppgaveListe,
        path: String,
        request: HttpServletRequest,
        sortering: Sortering,
        rekkefoelge: Rekkefoelge?,
    ): BehandlingerListResponse {
        oppgaveSearchComparisonService.compareBehandlinger(
            liste = liste,
            path = path,
            query = request.parameterMap.mapValues { (_, values) -> values.toList() },
            search = this,
            sortering = sortering,
            rekkefoelge = rekkefoelge,
        )
        return response
    }
}
