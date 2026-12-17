package no.nav.klage.search.api.view

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import java.util.UUID

/** [query] is the fødselsnummer or D-nummer. kabal-search also took enhet, but never used it. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class SearchPersonByFnrInput(
    val query: String,
)

/** As FnrSearchResponseWithoutPerson in kabal-search. */
data class OppgaverOmPersonResponse(
    val aapneBehandlinger: List<UUID>,
    val avsluttedeBehandlinger: List<UUID>,
    val feilregistrerteBehandlinger: List<UUID>,
    val paaVentBehandlinger: List<UUID>,
)

data class SaksbehandlereListResponse(
    val saksbehandlere: List<SaksbehandlerView>,
)

data class MedunderskrivereListResponse(
    val medunderskrivere: List<SaksbehandlerView>,
)

data class ROLListResponse(
    val rolList: List<SaksbehandlerView>,
)
