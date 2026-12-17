package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.klage.auth.AzureTokenType
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.logMethodDetails
import no.nav.klage.search.api.view.AntallUtgaatteFristerResponse
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.api.view.MineOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.MineUferdigeOppgaverQueryParams
import no.nav.klage.search.api.view.UtgaatteFristerQueryParams
import no.nav.klage.search.service.LedigeOppgaverService
import no.nav.klage.search.service.MineOppgaverService
import no.nav.klage.search.service.OppgaveSearchComparisonService
import org.slf4j.Logger
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
class SearchOppgaverController(
    private val ledigeOppgaverService: LedigeOppgaverService,
    private val mineOppgaverService: MineOppgaverService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallene i hvert endepunkt.
    private val oppgaveSearchComparisonService: OppgaveSearchComparisonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @Operation(
        summary = "Ledige oppgaver for innlogget saksbehandler",
        description = "Samme svar som /oppgaver/ledige i kabal-search, men hentet fra databasen i kabal-api.",
    )
    @GetMapping("/oppgaver/ledige", produces = ["application/json"])
    fun getLedigeOppgaver(queryParams: LedigeOppgaverQueryParams): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getLedigeOppgaver.name, logger = logger)

        // TODO(kabal-search-sammenligning): erstatt de tre linjene med return ledigeOppgaverService.getLedigeOppgaverForInnloggetSaksbehandler(queryParams).
        val search = ledigeOppgaverService.searchLedigeOppgaver(queryParams)
        oppgaveSearchComparisonService.compareLedigeOppgaver(queryParams = queryParams, search = search)
        return search.response
    }

    @Operation(
        summary = "Antall ledige oppgaver med utgått frist for innlogget saksbehandler",
        description = "Samme svar som /antalloppgavermedutgaattefrister i kabal-search, men hentet fra databasen i kabal-api.",
    )
    @GetMapping("/antalloppgavermedutgaattefrister", produces = ["application/json"])
    fun getAntallLedigeOppgaverMedUtgaattFrist(queryParams: UtgaatteFristerQueryParams): AntallUtgaatteFristerResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getAntallLedigeOppgaverMedUtgaattFrist.name, logger = logger)

        val antall = ledigeOppgaverService.countLedigeOppgaverMedUtgaattFrist(queryParams)
        // TODO(kabal-search-sammenligning): fjern linjen.
        oppgaveSearchComparisonService.compareUtgaatteFrister(queryParams = queryParams, antall = antall)
        return AntallUtgaatteFristerResponse(antall = antall)
    }

    @Operation(
        summary = "Uferdige oppgaver for innlogget saksbehandler",
        description = "Samme svar som /oppgaver/uferdige i kabal-search, men hentet fra databasen i kabal-api.",
    )
    @GetMapping("/oppgaver/uferdige", produces = ["application/json"])
    fun getUferdigeOppgaver(queryParams: MineUferdigeOppgaverQueryParams): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getUferdigeOppgaver.name, logger = logger)

        // TODO(kabal-search-sammenligning): erstatt de tre linjene med return mineOppgaverService.searchUferdigeOppgaver(queryParams).response.
        val search = mineOppgaverService.searchUferdigeOppgaver(queryParams)
        oppgaveSearchComparisonService.compareUferdigeOppgaver(queryParams = queryParams, search = search)
        return search.response
    }

    @Operation(
        summary = "Oppgaver satt på vent for innlogget saksbehandler",
        description = "Samme svar som /oppgaver/paavent i kabal-search, men hentet fra databasen i kabal-api.",
    )
    @GetMapping("/oppgaver/paavent", produces = ["application/json"])
    fun getOppgaverPaaVent(queryParams: MineOppgaverPaaVentQueryParams): BehandlingerListResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getOppgaverPaaVent.name, logger = logger)

        // TODO(kabal-search-sammenligning): erstatt de tre linjene med return mineOppgaverService.searchOppgaverPaaVent(queryParams).response.
        val search = mineOppgaverService.searchOppgaverPaaVent(queryParams)
        oppgaveSearchComparisonService.compareOppgaverPaaVent(queryParams = queryParams, search = search)
        return search.response
    }
}

/** Access depends on the saksbehandler's ident, groups and innstillinger, so a machine token is never enough. */
internal fun TokenUtil.requireInnloggetSaksbehandler(
    methodName: String,
    logger: Logger,
) {
    if (getCurrentTokenType() != AzureTokenType.OBO) {
        throw MissingTilgangException("Oppgavelister krever innlogget saksbehandler.")
    }
    logMethodDetails(
        methodName = methodName,
        innloggetIdent = getIdent(),
        logger = logger,
    )
}
