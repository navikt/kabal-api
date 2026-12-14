package no.nav.klage.oppgave.domain.events

import java.util.UUID

data class BehandlingDeletedInDevEvent(
    val behandlingId: UUID,
)
