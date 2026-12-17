package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.MedunderskrivereListResponse
import no.nav.klage.search.api.view.ROLListResponse
import no.nav.klage.search.api.view.SaksbehandlereListResponse
import no.nav.klage.search.service.OppgaveListe
import no.nav.klage.search.service.OppgaveSearchComparisonService
import no.nav.klage.search.service.SaksbehandlerListeService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** The saksbehandlere, medunderskrivere and ROL the oppgave tables can filter on. */
@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
class SearchSaksbehandlerController(
    private val saksbehandlerListeService: SaksbehandlerListeService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallene i hvert endepunkt.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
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
}
