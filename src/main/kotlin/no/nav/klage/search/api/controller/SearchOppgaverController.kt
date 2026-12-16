package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.klage.auth.AzureTokenType
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.logMethodDetails
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.service.LedigeOppgaverComparisonService
import no.nav.klage.search.service.LedigeOppgaverService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
class SearchOppgaverController(
    private val ledigeOppgaverService: LedigeOppgaverService,
    // TODO(kabal-search-sammenligning): fjern, sammen med kallet i getLedigeOppgaver.
    private val ledigeOppgaverComparisonService: LedigeOppgaverComparisonService,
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
        // Access depends on the saksbehandler's groups and innstillinger, so a machine token is never enough.
        if (tokenUtil.getCurrentTokenType() != AzureTokenType.OBO) {
            throw MissingTilgangException("Ledige oppgaver krever innlogget saksbehandler.")
        }
        logMethodDetails(
            methodName = ::getLedigeOppgaver.name,
            innloggetIdent = tokenUtil.getIdent(),
            logger = logger,
        )

        // TODO(kabal-search-sammenligning): erstatt de tre linjene med return ledigeOppgaverService.getLedigeOppgaverForInnloggetSaksbehandler(queryParams).
        val search = ledigeOppgaverService.searchLedigeOppgaver(queryParams)
        ledigeOppgaverComparisonService.compareWithKabalSearch(queryParams = queryParams, search = search)
        return search.response
    }
}
