package no.nav.klage.search.api.view

import java.time.LocalDate

/*
 * Query parameters for the lists moved from kabal-search, with the same names and defaults.
 * Typer, ytelser and hjemler only filter when given, unless the service says otherwise.
 */

/** Enhetens, anketeamets and Trygderettens tildelte uferdige oppgaver. Trygderetten sorts on ALDER by default. */
data class TildelteOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = null,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
    val tildelteSaksbehandlere: List<String> = emptyList(),
    val medunderskrivere: List<String> = emptyList(),
    val helperStatusList: List<HelperStatus> = emptyList(),
)

/** Enhetens, anketeamets and Trygderettens oppgaver på vent. */
data class TildelteOppgaverPaaVentQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.PAA_VENT_TO,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
    val tildelteSaksbehandlere: List<String> = emptyList(),
    val medunderskrivere: List<String> = emptyList(),
    val sattPaaVentReasonIds: List<String> = emptyList(),
)

/** Ledige oppgaver for anketeamet and Trygderetten. Innstillinger do not apply. Trygderetten sorts on ALDER by default. */
data class OppgavestyringLedigeOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = null,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
)

/** ROL oppgaver that are ledige or uferdige, for ROL and KROL. KROL can filter on [tildelteRol]. */
data class RolOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.FRIST,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
    val tildelteRol: List<String> = emptyList(),
)

/** Oppgaver returned from ROL. Without dates, everything returned up to and including today. */
data class ReturnerteRolOppgaverQueryParams(
    val typer: List<String> = emptyList(),
    val ytelser: List<String> = emptyList(),
    val hjemler: List<String> = emptyList(),
    val rekkefoelge: Rekkefoelge? = Rekkefoelge.STIGENDE,
    val sortering: Sortering? = Sortering.RETURNERT_FRA_ROL,
    val returnertFrom: LocalDate? = null,
    val returnertTo: LocalDate? = null,
    val fristFrom: LocalDate? = null,
    val fristTo: LocalDate? = null,
    val varsletFristFrom: LocalDate? = null,
    val varsletFristTo: LocalDate? = null,
)
