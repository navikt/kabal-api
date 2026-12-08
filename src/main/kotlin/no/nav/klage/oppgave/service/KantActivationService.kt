package no.nav.klage.oppgave.service

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.ZonedDateTime

@Service
class KantActivationService(
    @Value($$"${KANT_LEGACY_ACTIVATION:}") activation: String,
) {
    internal val activationInstant = activation.takeIf { it.isNotBlank() }?.let { ZonedDateTime.parse(it).toInstant() }

    fun isActive(now: Instant = Instant.now()): Boolean = activationInstant?.let { !now.isBefore(it) } ?: false
}
