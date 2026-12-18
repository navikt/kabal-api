package no.nav.klage.search.service

import no.nav.klage.oppgave.repositories.BehandlingRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime
import java.util.UUID

/** The queries behind POST /internal/backfill-medunderskriver-enhet. */
@ActiveProfiles("local")
@DataJpaTest
class MedunderskriverEnhetBackfillQueryTest : OppgaveSearchTestBase() {
    @Autowired
    lateinit var behandlingRepository: BehandlingRepository

    private val medunderskriver = "Z222222"
    private val annenMedunderskriver = "Z333333"

    @Test
    fun `finds and fills only open behandlinger without enhet`() {
        val aapen = insertKlagebehandling(medunderskriverIdent = medunderskriver)
        val harEnhet = insertKlagebehandling(medunderskriverIdent = medunderskriver, medunderskriverEnhet = "4200")
        val avsluttet = insertKlagebehandling(medunderskriverIdent = medunderskriver, avsluttetAvSaksbehandler = LocalDateTime.now())
        val feilregistrert = insertKlagebehandling(medunderskriverIdent = medunderskriver, feilregistrert = true)
        val annen = insertKlagebehandling(medunderskriverIdent = annenMedunderskriver)
        insertKlagebehandling()

        assertThat(behandlingRepository.findMedunderskrivereWithoutEnhetOnOpenBehandlinger())
            .containsExactlyInAnyOrder(medunderskriver, annenMedunderskriver)

        val updated = behandlingRepository.setMedunderskriverEnhetOnOpenBehandlinger(navIdent = medunderskriver, enhet = "4295")
        testEntityManager.clear()

        assertThat(updated).isEqualTo(1)
        assertThat(enhetFor(aapen.id)).isEqualTo("4295")
        assertThat(enhetFor(harEnhet.id)).isEqualTo("4200")
        assertThat(enhetFor(avsluttet.id)).isNull()
        assertThat(enhetFor(feilregistrert.id)).isNull()
        assertThat(enhetFor(annen.id)).isNull()
        assertThat(behandlingRepository.findMedunderskrivereWithoutEnhetOnOpenBehandlinger()).containsExactly(annenMedunderskriver)
    }

    private fun enhetFor(id: UUID) =
        behandlingRepository
            .findById(id)
            .get()
            .medunderskriver
            ?.enhet
}
