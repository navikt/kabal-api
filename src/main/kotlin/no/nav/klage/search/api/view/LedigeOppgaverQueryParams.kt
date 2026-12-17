package no.nav.klage.search.api.view

import java.time.LocalDate

data class LedigeOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.FRIST,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
)

enum class Rekkefoelge {
    STIGENDE,
    SYNKENDE,
}

enum class Sortering {
    FRIST,
    MOTTATT,
    ALDER,
    PAA_VENT_FROM,
    PAA_VENT_TO,
    AVSLUTTET_AV_SAKSBEHANDLER,
    RETURNERT_FRA_ROL,
    VARSLET_FRIST,
    SENDT_TIL_TRYGDERETTEN,
}
