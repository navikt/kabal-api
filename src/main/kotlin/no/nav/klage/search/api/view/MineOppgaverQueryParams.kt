package no.nav.klage.search.api.view

import java.time.LocalDate

/** As /oppgaver/uferdige in kabal-search. Typer, ytelser and hjemler only filter when given. */
data class MineUferdigeOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.FRIST,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
    val helperStatusList: List<HelperStatus> = emptyList(),
)

/** As /oppgaver/paavent in kabal-search. Typer, ytelser and hjemler only filter when given. */
data class MineOppgaverPaaVentQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.PAA_VENT_TO,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
    val sattPaaVentReasonIds: List<String> = emptyList(),
)

/** As /antalloppgavermedutgaattefrister in kabal-search. Restricted to the saksbehandler's innstillinger. */
data class UtgaatteFristerQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
)

data class AntallUtgaatteFristerResponse(
    val antall: Int,
)

/** Where the medunderskriver and ROL steps are. Several statuses match any of them. */
enum class HelperStatus {
    SENDT_TIL_MU,
    RETURNERT_FRA_MU,
    RETURNERT_FRA_MU_MED_GODKJENNING,
    RETURNERT_FRA_MU_UTEN_GODKJENNING,
    SENDT_TIL_FELLES_ROL_KOE,
    SENDT_TIL_ROL,
    RETURNERT_FRA_ROL,
    MU,
    ROL,
}
