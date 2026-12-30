package no.nav.klage.oppgave.domain.events

import java.util.UUID

data class BehandlingReadyForAvslutningEvent(
    val behandlingId: UUID,
)
