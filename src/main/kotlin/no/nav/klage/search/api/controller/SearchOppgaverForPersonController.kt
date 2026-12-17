package no.nav.klage.search.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.OppgaverOmPersonResponse
import no.nav.klage.search.api.view.SearchPersonByFnrInput
import no.nav.klage.search.service.OppgaverForPersonService
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Search on fødselsnummer. Every search is written to the audit log. */
@RestController
@RequestMapping("/search")
@Tag(name = "kabal-api-search")
class SearchOppgaverForPersonController(
    private val oppgaverForPersonService: OppgaverForPersonService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @Operation(
        summary = "Oppgaver som gjelder en person",
        description = "Alle behandlinger saksbehandler har tilgang til om personen, gruppert etter status. Skriver til auditloggen.",
    )
    @PostMapping("/oppgaver", produces = ["application/json"])
    fun getOppgaverForPerson(
        @RequestBody input: SearchPersonByFnrInput,
    ): OppgaverOmPersonResponse {
        tokenUtil.requireInnloggetSaksbehandler(methodName = ::getOppgaverForPerson.name, logger = logger)
        return oppgaverForPersonService.searchOppgaverForPerson(fnr = input.query).response
    }
}
