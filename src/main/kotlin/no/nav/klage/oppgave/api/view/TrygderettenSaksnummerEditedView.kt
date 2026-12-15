package no.nav.klage.oppgave.api.view

import java.time.LocalDateTime

data class TrygderettenSaksnummerEditedView(
    val modified: LocalDateTime,
    val trygderettenSaksnummerIsDuplicate: Boolean,
)
