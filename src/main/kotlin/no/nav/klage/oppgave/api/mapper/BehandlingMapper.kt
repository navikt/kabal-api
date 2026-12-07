package no.nav.klage.oppgave.api.mapper

import no.nav.klage.dokument.domain.dokumenterunderarbeid.Adresse
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.oppgave.api.view.BehandlingDetaljerView
import no.nav.klage.oppgave.api.view.BehandlingFullfoertView
import no.nav.klage.oppgave.api.view.EnhetView
import no.nav.klage.oppgave.api.view.FlowStateView
import no.nav.klage.oppgave.api.view.MedunderskriverFlowStateResponse
import no.nav.klage.oppgave.api.view.MedunderskriverWrapped
import no.nav.klage.oppgave.api.view.OppgaveView
import no.nav.klage.oppgave.api.view.RolView
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import no.nav.klage.oppgave.api.view.TilknyttetDokument
import no.nav.klage.oppgave.api.view.VedtakView
import no.nav.klage.oppgave.clients.ereg.EregClient
import no.nav.klage.oppgave.clients.ereg.NoekkelInfoOmOrganisasjon
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.clients.klagelookup.PostadresseResponse
import no.nav.klage.oppgave.clients.krrproxy.DigitalKontaktinformasjon
import no.nav.klage.oppgave.clients.krrproxy.KrrProxyClient
import no.nav.klage.oppgave.clients.norg2.Enhet
import no.nav.klage.oppgave.clients.norg2.Norg2Client
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingEtterTrygderettenOpphevet
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithTrygderettenMetadata
import no.nav.klage.oppgave.domain.behandling.BehandlingWithTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithVarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.Omgjoeringskravbehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.person.Person
import no.nav.klage.oppgave.repositories.PersonProtectionRepository
import no.nav.klage.oppgave.repositories.SakPersongalleriRepository
import no.nav.klage.oppgave.service.DokDistKanalService
import no.nav.klage.oppgave.service.KodeverkService
import no.nav.klage.oppgave.service.PersonService
import no.nav.klage.oppgave.service.SaksbehandlerService
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getTeamLogger
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.util.UUID

@Service
@Transactional
class BehandlingMapper(
    private val norg2Client: Norg2Client,
    private val eregClient: EregClient,
    private val saksbehandlerService: SaksbehandlerService,
    private val krrProxyClient: KrrProxyClient,
    private val kodeverkService: KodeverkService,
    private val klageLookupGateway: KlageLookupGateway,
    private val dokDistKanalService: DokDistKanalService,
    private val personService: PersonService,
    private val sakPersongalleriRepository: SakPersongalleriRepository,
    private val personProtectionRepository: PersonProtectionRepository,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getTeamLogger()
    }

    fun mapBehandlingToBehandlingDetaljerView(behandling: Behandling): BehandlingDetaljerView {
        val person = getSakenGjelderAsPerson(behandling)
        return when (behandling) {
            is Klagebehandling -> {
                mapKlagebehandlingToBehandlingDetaljerView(
                    klagebehandling = behandling,
                    person = person,
                )
            }

            is AnkebehandlingFoer2027 -> {
                mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
                    ankebehandling = behandling,
                    person = person,
                )
            }

            is AnkebehandlingEtter2027 -> {
                mapAnkebehandlingEtter2027ToBehandlingDetaljerView(
                    ankebehandling = behandling,
                    person = person,
                )
            }

            is AnkeITrygderettenbehandlingFoer2027,
            is AnkeITrygderettenbehandlingEtter2027,
            is GjenopptakITrygderettenbehandlingFoer2027,
            is GjenopptakITrygderettenbehandlingEtter2027,
            -> {
                mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                    behandling = behandling,
                    person = person,
                )
            }

            is BehandlingEtterTrygderettenOpphevet -> {
                mapBehandlingEtterTROpphevetToBehandlingDetaljerView(
                    behandlingEtterTrygderettenOpphevet = behandling,
                    person = person,
                )
            }

            is Omgjoeringskravbehandling -> {
                mapOmgjoeringskravbehandlingToBehandlingDetaljerView(
                    omgjoeringskravbehandling = behandling,
                    person = person,
                )
            }

            is GjenopptaksbehandlingFoer2027 -> {
                mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
                    gjenopptaksbehandling = behandling,
                    person = person,
                )
            }

            is GjenopptaksbehandlingEtter2027 -> {
                mapGjenopptaksbehandlingEtter2027ToBehandlingDetaljerView(
                    gjenopptaksbehandling = behandling,
                    person = person,
                )
            }

            else -> {
                error("Unknown Behandling subtype: ${behandling::class.java.name}")
            }
        }
    }

    private fun getSakenGjelderAsPerson(behandling: Behandling): Person {
        val person =
            personService.getPerson(
                fnr = behandling.sakenGjelder.partId.value,
            )
        return person
    }

    fun mapKlagebehandlingToBehandlingDetaljerView(
        klagebehandling: Klagebehandling,
        person: Person,
    ): BehandlingDetaljerView {
        val enhetNavn = klagebehandling.avsenderEnhetFoersteinstans.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = klagebehandling.id,
            fraNAVEnhet = klagebehandling.avsenderEnhetFoersteinstans,
            fraNAVEnhetNavn = enhetNavn,
            mottattVedtaksinstans = klagebehandling.mottattVedtaksinstans,
            sakenGjelder = getSakenGjelderView(behandling = klagebehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = klagebehandling.klager.id,
                    partId = klagebehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                klagebehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = klagebehandling.ytelse.toTema().id,
            ytelseId = klagebehandling.ytelse.id,
            typeId = klagebehandling.type.id,
            mottattKlageinstans = klagebehandling.mottattKlageinstans.toLocalDate(),
            tildelt = klagebehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = klagebehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = klagebehandling.ferdigstilling != null,
            frist = klagebehandling.frist,
            datoSendtMedunderskriver = klagebehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = klagebehandling.hjemler.map { it.id },
            modified = klagebehandling.modified,
            created = klagebehandling.created,
            resultat = klagebehandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = klagebehandling.kommentarFraFoersteinstans,
            tilknyttedeDokumenter =
                klagebehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference =
                if (klagebehandling.feilregistrering == null &&
                    klagebehandling.kakaKvalitetsvurderingId != null
                ) {
                    BehandlingDetaljerView.KvalitetsvurderingReference(
                        id = klagebehandling.kakaKvalitetsvurderingId!!,
                        version = klagebehandling.kakaKvalitetsvurderingVersion,
                    )
                } else {
                    null
                },
            sattPaaVent = klagebehandling.sattPaaVent,
            feilregistrering = klagebehandling.feilregistrering.toView(),
            fagsystemId = klagebehandling.fagsystem.id,
            relevantDocumentIdList =
                klagebehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = klagebehandling.getSaksnummer(),
            rol = klagebehandling.toROLView(),
            medunderskriver = klagebehandling.toMedunderskriverView(),
            saksbehandler = klagebehandling.toSaksbehandlerView(),
            previousSaksbehandler = klagebehandling.toPreviousSaksbehandlerView(),
            varsletFrist = klagebehandling.varsletBehandlingstid?.varsletFrist,
            gosysOppgaveId = klagebehandling.gosysOppgaveId,
            tilbakekreving = klagebehandling.tilbakekreving,
            timesPreviouslyExtended = klagebehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = klagebehandling.gosysOppgaveRequired,
        )
    }

    fun mapOmgjoeringskravbehandlingToBehandlingDetaljerView(
        omgjoeringskravbehandling: Omgjoeringskravbehandling,
        person: Person,
    ): BehandlingDetaljerView {
        val enhetNavn = omgjoeringskravbehandling.klageBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = omgjoeringskravbehandling.id,
            fraNAVEnhet = omgjoeringskravbehandling.klageBehandlendeEnhet,
            fraNAVEnhetNavn = enhetNavn,
            sakenGjelder = getSakenGjelderView(behandling = omgjoeringskravbehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = omgjoeringskravbehandling.klager.id,
                    partId = omgjoeringskravbehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                omgjoeringskravbehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = omgjoeringskravbehandling.ytelse.toTema().id,
            ytelseId = omgjoeringskravbehandling.ytelse.id,
            typeId = omgjoeringskravbehandling.type.id,
            mottattKlageinstans = omgjoeringskravbehandling.mottattKlageinstans.toLocalDate(),
            tildelt = omgjoeringskravbehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = omgjoeringskravbehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = omgjoeringskravbehandling.ferdigstilling != null,
            frist = omgjoeringskravbehandling.frist,
            datoSendtMedunderskriver = omgjoeringskravbehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = omgjoeringskravbehandling.hjemler.map { it.id },
            modified = omgjoeringskravbehandling.modified,
            created = omgjoeringskravbehandling.created,
            resultat = omgjoeringskravbehandling.mapToVedtakView(),
            tilknyttedeDokumenter =
                omgjoeringskravbehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference =
                if (omgjoeringskravbehandling.feilregistrering == null &&
                    omgjoeringskravbehandling.kakaKvalitetsvurderingId != null
                ) {
                    BehandlingDetaljerView.KvalitetsvurderingReference(
                        id = omgjoeringskravbehandling.kakaKvalitetsvurderingId!!,
                        version = omgjoeringskravbehandling.kakaKvalitetsvurderingVersion,
                    )
                } else {
                    null
                },
            sattPaaVent = omgjoeringskravbehandling.sattPaaVent,
            feilregistrering = omgjoeringskravbehandling.feilregistrering.toView(),
            fagsystemId = omgjoeringskravbehandling.fagsystem.id,
            relevantDocumentIdList =
                omgjoeringskravbehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = omgjoeringskravbehandling.getSaksnummer(),
            rol = omgjoeringskravbehandling.toROLView(),
            medunderskriver = omgjoeringskravbehandling.toMedunderskriverView(),
            saksbehandler = omgjoeringskravbehandling.toSaksbehandlerView(),
            previousSaksbehandler = omgjoeringskravbehandling.toPreviousSaksbehandlerView(),
            varsletFrist = omgjoeringskravbehandling.varsletBehandlingstid?.varsletFrist,
            gosysOppgaveId = omgjoeringskravbehandling.gosysOppgaveId,
            kommentarFraVedtaksinstans = null,
            tilbakekreving = omgjoeringskravbehandling.tilbakekreving,
            timesPreviouslyExtended = omgjoeringskravbehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = omgjoeringskravbehandling.gosysOppgaveRequired,
        )
    }

    private fun Behandling.toPreviousSaksbehandlerView(): SaksbehandlerView? =
        previousSaksbehandlerident?.let {
            SaksbehandlerView(
                navIdent = it,
                navn = saksbehandlerService.getNameForIdentDefaultIfNull(it),
            )
        }

    private fun Behandling.toSaksbehandlerView(): SaksbehandlerView? =
        tildeling?.saksbehandlerident?.let {
            SaksbehandlerView(
                navIdent = it,
                navn = saksbehandlerService.getNameForIdentDefaultIfNull(it),
            )
        }

    private fun Behandling.toROLView(): BehandlingDetaljerView.CombinedMedunderskriverAndROLView =
        BehandlingDetaljerView.CombinedMedunderskriverAndROLView(
            employee =
                if (rolIdent != null) {
                    SaksbehandlerView(
                        navIdent = rolIdent!!,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(rolIdent!!),
                    )
                } else {
                    null
                },
            flowState = rolFlowState,
            returnedFromROLDate = rolReturnedDate?.toLocalDate(),
        )

    private fun Behandling.toMedunderskriverView(): BehandlingDetaljerView.CombinedMedunderskriverAndROLView =
        BehandlingDetaljerView.CombinedMedunderskriverAndROLView(
            employee =
                if (medunderskriver?.saksbehandlerident != null) {
                    SaksbehandlerView(
                        navIdent = medunderskriver?.saksbehandlerident!!,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(medunderskriver?.saksbehandlerident!!),
                    )
                } else {
                    null
                },
            flowState = medunderskriverFlowState,
            returnedFromROLDate = null,
        )

    fun mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
        ankebehandling: AnkebehandlingFoer2027,
        person: Person,
    ): BehandlingDetaljerView {
        val forrigeEnhetNavn = ankebehandling.klageBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = ankebehandling.id,
            fraNAVEnhet = ankebehandling.klageBehandlendeEnhet,
            fraNAVEnhetNavn = forrigeEnhetNavn,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = ankebehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = ankebehandling.klager.id,
                    partId = ankebehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                ankebehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = ankebehandling.ytelse.toTema().id,
            ytelseId = ankebehandling.ytelse.id,
            typeId = ankebehandling.type.id,
            mottattKlageinstans = ankebehandling.mottattKlageinstans.toLocalDate(),
            tildelt = ankebehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = ankebehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = ankebehandling.ferdigstilling != null,
            frist = ankebehandling.frist,
            datoSendtMedunderskriver = ankebehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = ankebehandling.hjemler.map { it.id },
            modified = ankebehandling.modified,
            created = ankebehandling.created,
            resultat = ankebehandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                ankebehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference =
                if (ankebehandling.kantReference == null &&
                    ankebehandling.feilregistrering == null &&
                    ankebehandling.kakaKvalitetsvurderingId != null
                ) {
                    BehandlingDetaljerView.KvalitetsvurderingReference(
                        id = ankebehandling.kakaKvalitetsvurderingId!!,
                        version = ankebehandling.kakaKvalitetsvurderingVersion,
                    )
                } else {
                    null
                },
            sattPaaVent = ankebehandling.sattPaaVent,
            feilregistrering = ankebehandling.feilregistrering.toView(),
            fagsystemId = ankebehandling.fagsystem.id,
            paaanketVedtaksdato = ankebehandling.paaanketVedtaksdato,
            forsterketRett = ankebehandling.forsterketRett,
            kantReference = ankebehandling.kantReference,
            trygderettenSaksnummer = (ankebehandling as? BehandlingWithTrygderettenSaksnummer)?.trygderettenSaksnummer,
            relevantDocumentIdList =
                ankebehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = ankebehandling.getSaksnummer(),
            rol = ankebehandling.toROLView(),
            medunderskriver = ankebehandling.toMedunderskriverView(),
            saksbehandler = ankebehandling.toSaksbehandlerView(),
            previousSaksbehandler = ankebehandling.toPreviousSaksbehandlerView(),
            varsletFrist = ankebehandling.varsletBehandlingstid?.varsletFrist,
            gosysOppgaveId = ankebehandling.gosysOppgaveId,
            tilbakekreving = ankebehandling.tilbakekreving,
            timesPreviouslyExtended = ankebehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = ankebehandling.gosysOppgaveRequired,
        )
    }

    fun mapAnkebehandlingEtter2027ToBehandlingDetaljerView(
        ankebehandling: AnkebehandlingEtter2027,
        person: Person,
    ): BehandlingDetaljerView {
        val forrigeEnhetNavn = ankebehandling.klageBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = ankebehandling.id,
            fraNAVEnhet = ankebehandling.klageBehandlendeEnhet,
            fraNAVEnhetNavn = forrigeEnhetNavn,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = ankebehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = ankebehandling.klager.id,
                    partId = ankebehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                ankebehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = ankebehandling.ytelse.toTema().id,
            ytelseId = ankebehandling.ytelse.id,
            typeId = ankebehandling.type.id,
            mottattKlageinstans = ankebehandling.mottattKlageinstans.toLocalDate(),
            tildelt = ankebehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = ankebehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = ankebehandling.ferdigstilling != null,
            frist = ankebehandling.frist,
            datoSendtMedunderskriver = ankebehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = ankebehandling.hjemler.map { it.id },
            modified = ankebehandling.modified,
            created = ankebehandling.created,
            resultat = ankebehandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                ankebehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference = null,
            sattPaaVent = ankebehandling.sattPaaVent,
            feilregistrering = ankebehandling.feilregistrering.toView(),
            fagsystemId = ankebehandling.fagsystem.id,
            paaanketVedtaksdato = ankebehandling.paaanketVedtaksdato,
            forsterketRett = ankebehandling.forsterketRett,
            kantReference = ankebehandling.kantReference,
            trygderettenSaksnummer = (ankebehandling as? BehandlingWithTrygderettenSaksnummer)?.trygderettenSaksnummer,
            relevantDocumentIdList =
                ankebehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = ankebehandling.getSaksnummer(),
            rol = ankebehandling.toROLView(),
            medunderskriver = ankebehandling.toMedunderskriverView(),
            saksbehandler = ankebehandling.toSaksbehandlerView(),
            previousSaksbehandler = ankebehandling.toPreviousSaksbehandlerView(),
            varsletFrist = null,
            gosysOppgaveId = ankebehandling.gosysOppgaveId,
            tilbakekreving = ankebehandling.tilbakekreving,
            timesPreviouslyExtended = ankebehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = ankebehandling.gosysOppgaveRequired,
        )
    }

    fun mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
        behandling: BehandlingITrygderetten,
        person: Person,
    ): BehandlingDetaljerView {
        behandling as Behandling

        return BehandlingDetaljerView(
            id = behandling.id,
            fraNAVEnhet = null,
            fraNAVEnhetNavn = null,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = behandling, person = person),
            klager =
                getPartView(
                    technicalPartId = behandling.klager.id,
                    partId = behandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                behandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = behandling.ytelse.toTema().id,
            ytelseId = behandling.ytelse.id,
            typeId = behandling.type.id,
            mottattKlageinstans = behandling.mottattKlageinstans.toLocalDate(),
            tildelt = behandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = behandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = behandling.ferdigstilling != null,
            frist = behandling.frist,
            datoSendtMedunderskriver = behandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = behandling.hjemler.map { it.id },
            modified = behandling.modified,
            created = behandling.created,
            resultat = behandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                behandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference = null,
            sattPaaVent = behandling.sattPaaVent,
            sendtTilTrygderetten = behandling.sendtTilTrygderetten,
            kjennelseMottatt = behandling.kjennelseMottatt,
            paaanketVedtaksdato = (behandling as BehandlingWithTrygderettenMetadata).paaanketVedtaksdato,
            forsterketRett = behandling.forsterketRett,
            kantReference =
                when (behandling) {
                    is BehandlingWithKantReference -> behandling.kantReference
                    is BehandlingWithEventualKantReference -> behandling.kantReference
                    else -> null
                },
            trygderettenSaksnummer =
                when (behandling) {
                    is BehandlingWithTrygderettenSaksnummer -> behandling.trygderettenSaksnummer
                    is BehandlingWithEventualTrygderettenSaksnummer -> behandling.trygderettenSaksnummer
                    else -> null
                },
            feilregistrering = behandling.feilregistrering.toView(),
            fagsystemId = behandling.fagsystem.id,
            relevantDocumentIdList =
                behandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = behandling.getSaksnummer(),
            rol = behandling.toROLView(),
            medunderskriver = behandling.toMedunderskriverView(),
            saksbehandler = behandling.toSaksbehandlerView(),
            previousSaksbehandler = behandling.toPreviousSaksbehandlerView(),
            varsletFrist = null,
            gosysOppgaveId = behandling.gosysOppgaveId,
            tilbakekreving = behandling.tilbakekreving,
            timesPreviouslyExtended = behandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = behandling.gosysOppgaveRequired,
        )
    }

    fun mapBehandlingEtterTROpphevetToBehandlingDetaljerView(
        behandlingEtterTrygderettenOpphevet: BehandlingEtterTrygderettenOpphevet,
        person: Person,
    ): BehandlingDetaljerView {
        val forrigeEnhetNavn =
            behandlingEtterTrygderettenOpphevet.ankeBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = behandlingEtterTrygderettenOpphevet.id,
            fraNAVEnhet = behandlingEtterTrygderettenOpphevet.ankeBehandlendeEnhet,
            fraNAVEnhetNavn = forrigeEnhetNavn,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = behandlingEtterTrygderettenOpphevet, person = person),
            klager =
                getPartView(
                    technicalPartId = behandlingEtterTrygderettenOpphevet.klager.id,
                    partId = behandlingEtterTrygderettenOpphevet.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                behandlingEtterTrygderettenOpphevet.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = behandlingEtterTrygderettenOpphevet.ytelse.toTema().id,
            ytelseId = behandlingEtterTrygderettenOpphevet.ytelse.id,
            typeId = behandlingEtterTrygderettenOpphevet.type.id,
            mottattKlageinstans = behandlingEtterTrygderettenOpphevet.mottattKlageinstans.toLocalDate(),
            tildelt = behandlingEtterTrygderettenOpphevet.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = behandlingEtterTrygderettenOpphevet.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = behandlingEtterTrygderettenOpphevet.ferdigstilling != null,
            frist = behandlingEtterTrygderettenOpphevet.frist,
            datoSendtMedunderskriver = behandlingEtterTrygderettenOpphevet.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = behandlingEtterTrygderettenOpphevet.hjemler.map { it.id },
            modified = behandlingEtterTrygderettenOpphevet.modified,
            created = behandlingEtterTrygderettenOpphevet.created,
            resultat = behandlingEtterTrygderettenOpphevet.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                behandlingEtterTrygderettenOpphevet.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference =
                if (behandlingEtterTrygderettenOpphevet.feilregistrering == null &&
                    behandlingEtterTrygderettenOpphevet.kakaKvalitetsvurderingId != null
                ) {
                    BehandlingDetaljerView.KvalitetsvurderingReference(
                        id = behandlingEtterTrygderettenOpphevet.kakaKvalitetsvurderingId!!,
                        version = behandlingEtterTrygderettenOpphevet.kakaKvalitetsvurderingVersion,
                    )
                } else {
                    null
                },
            sattPaaVent = behandlingEtterTrygderettenOpphevet.sattPaaVent,
            feilregistrering = behandlingEtterTrygderettenOpphevet.feilregistrering.toView(),
            fagsystemId = behandlingEtterTrygderettenOpphevet.fagsystem.id,
            relevantDocumentIdList =
                behandlingEtterTrygderettenOpphevet.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = behandlingEtterTrygderettenOpphevet.getSaksnummer(),
            rol = behandlingEtterTrygderettenOpphevet.toROLView(),
            medunderskriver = behandlingEtterTrygderettenOpphevet.toMedunderskriverView(),
            saksbehandler = behandlingEtterTrygderettenOpphevet.toSaksbehandlerView(),
            previousSaksbehandler = behandlingEtterTrygderettenOpphevet.toPreviousSaksbehandlerView(),
            varsletFrist = behandlingEtterTrygderettenOpphevet.varsletBehandlingstid?.varsletFrist,
            kjennelseMottatt = behandlingEtterTrygderettenOpphevet.kjennelseMottatt,
            gosysOppgaveId = behandlingEtterTrygderettenOpphevet.gosysOppgaveId,
            tilbakekreving = behandlingEtterTrygderettenOpphevet.tilbakekreving,
            timesPreviouslyExtended = behandlingEtterTrygderettenOpphevet.getTimesPreviouslyExtended(),
            requiresGosysOppgave = behandlingEtterTrygderettenOpphevet.gosysOppgaveRequired,
        )
    }

    fun mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
        gjenopptaksbehandling: GjenopptaksbehandlingFoer2027,
        person: Person,
    ): BehandlingDetaljerView {
        val forrigeEnhetNavn = gjenopptaksbehandling.klageBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = gjenopptaksbehandling.id,
            fraNAVEnhet = gjenopptaksbehandling.klageBehandlendeEnhet,
            fraNAVEnhetNavn = forrigeEnhetNavn,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = gjenopptaksbehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = gjenopptaksbehandling.klager.id,
                    partId = gjenopptaksbehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                gjenopptaksbehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = gjenopptaksbehandling.ytelse.toTema().id,
            ytelseId = gjenopptaksbehandling.ytelse.id,
            typeId = gjenopptaksbehandling.type.id,
            mottattKlageinstans = gjenopptaksbehandling.mottattKlageinstans.toLocalDate(),
            tildelt = gjenopptaksbehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = gjenopptaksbehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = gjenopptaksbehandling.ferdigstilling != null,
            frist = gjenopptaksbehandling.frist,
            datoSendtMedunderskriver = gjenopptaksbehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = gjenopptaksbehandling.hjemler.map { it.id },
            modified = gjenopptaksbehandling.modified,
            created = gjenopptaksbehandling.created,
            resultat = gjenopptaksbehandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                gjenopptaksbehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference =
                if (gjenopptaksbehandling.kantReference == null &&
                    gjenopptaksbehandling.feilregistrering == null &&
                    gjenopptaksbehandling.kakaKvalitetsvurderingId != null
                ) {
                    BehandlingDetaljerView.KvalitetsvurderingReference(
                        id = gjenopptaksbehandling.kakaKvalitetsvurderingId!!,
                        version = gjenopptaksbehandling.kakaKvalitetsvurderingVersion,
                    )
                } else {
                    null
                },
            sattPaaVent = gjenopptaksbehandling.sattPaaVent,
            feilregistrering = gjenopptaksbehandling.feilregistrering.toView(),
            fagsystemId = gjenopptaksbehandling.fagsystem.id,
            paaanketVedtaksdato = gjenopptaksbehandling.paaanketVedtaksdato,
            forsterketRett = gjenopptaksbehandling.forsterketRett,
            kantReference = gjenopptaksbehandling.kantReference,
            relevantDocumentIdList =
                gjenopptaksbehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = gjenopptaksbehandling.getSaksnummer(),
            rol = gjenopptaksbehandling.toROLView(),
            medunderskriver = gjenopptaksbehandling.toMedunderskriverView(),
            saksbehandler = gjenopptaksbehandling.toSaksbehandlerView(),
            previousSaksbehandler = gjenopptaksbehandling.toPreviousSaksbehandlerView(),
            varsletFrist = gjenopptaksbehandling.varsletBehandlingstid?.varsletFrist,
            gosysOppgaveId = gjenopptaksbehandling.gosysOppgaveId,
            tilbakekreving = gjenopptaksbehandling.tilbakekreving,
            timesPreviouslyExtended = gjenopptaksbehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = gjenopptaksbehandling.gosysOppgaveRequired,
        )
    }

    fun mapGjenopptaksbehandlingEtter2027ToBehandlingDetaljerView(
        gjenopptaksbehandling: GjenopptaksbehandlingEtter2027,
        person: Person,
    ): BehandlingDetaljerView {
        val forrigeEnhetNavn = gjenopptaksbehandling.klageBehandlendeEnhet.let { norg2Client.fetchEnhet(it) }.navn

        return BehandlingDetaljerView(
            id = gjenopptaksbehandling.id,
            fraNAVEnhet = gjenopptaksbehandling.klageBehandlendeEnhet,
            fraNAVEnhetNavn = forrigeEnhetNavn,
            mottattVedtaksinstans = null,
            sakenGjelder = getSakenGjelderView(behandling = gjenopptaksbehandling, person = person),
            klager =
                getPartView(
                    technicalPartId = gjenopptaksbehandling.klager.id,
                    partId = gjenopptaksbehandling.klager.partId,
                    navn = null,
                    address = null,
                ),
            prosessfullmektig =
                gjenopptaksbehandling.prosessfullmektig?.let {
                    getPartView(
                        technicalPartId = it.id,
                        partId = it.partId,
                        navn = it.navn,
                        address = it.address,
                    )
                },
            temaId = gjenopptaksbehandling.ytelse.toTema().id,
            ytelseId = gjenopptaksbehandling.ytelse.id,
            typeId = gjenopptaksbehandling.type.id,
            mottattKlageinstans = gjenopptaksbehandling.mottattKlageinstans.toLocalDate(),
            tildelt = gjenopptaksbehandling.tildeling?.tidspunkt?.toLocalDate(),
            avsluttetAvSaksbehandlerDate = gjenopptaksbehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = gjenopptaksbehandling.ferdigstilling != null,
            frist = gjenopptaksbehandling.frist,
            datoSendtMedunderskriver = gjenopptaksbehandling.medunderskriver?.tidspunkt?.toLocalDate(),
            hjemmelIdList = gjenopptaksbehandling.hjemler.map { it.id },
            modified = gjenopptaksbehandling.modified,
            created = gjenopptaksbehandling.created,
            resultat = gjenopptaksbehandling.mapToVedtakView(),
            kommentarFraVedtaksinstans = null,
            tilknyttedeDokumenter =
                gjenopptaksbehandling.saksdokumenter
                    .map {
                        TilknyttetDokument(
                            journalpostId = it.journalpostId,
                            dokumentInfoId = it.dokumentInfoId,
                        )
                    }.toSet(),
            egenAnsatt = person.egenAnsatt,
            fortrolig = person.fortrolig,
            strengtFortrolig = person.strengtFortrolig || person.strengtFortroligUtland,
            vergemaalEllerFremtidsfullmakt = person.vergemaalEllerFremtidsfullmakt,
            dead = person.doed,
            sikkerhetstiltak = person.sikkerhetstiltak(),
            kvalitetsvurderingReference = null,
            sattPaaVent = gjenopptaksbehandling.sattPaaVent,
            feilregistrering = gjenopptaksbehandling.feilregistrering.toView(),
            fagsystemId = gjenopptaksbehandling.fagsystem.id,
            paaanketVedtaksdato = gjenopptaksbehandling.paaanketVedtaksdato,
            forsterketRett = gjenopptaksbehandling.forsterketRett,
            kantReference = gjenopptaksbehandling.kantReference,
            trygderettenSaksnummer = (gjenopptaksbehandling as? BehandlingWithTrygderettenSaksnummer)?.trygderettenSaksnummer,
            relevantDocumentIdList =
                gjenopptaksbehandling.saksdokumenter
                    .map {
                        it.dokumentInfoId
                    }.toSet(),
            saksnummer = gjenopptaksbehandling.getSaksnummer(),
            rol = gjenopptaksbehandling.toROLView(),
            medunderskriver = gjenopptaksbehandling.toMedunderskriverView(),
            saksbehandler = gjenopptaksbehandling.toSaksbehandlerView(),
            previousSaksbehandler = gjenopptaksbehandling.toPreviousSaksbehandlerView(),
            varsletFrist = null,
            gosysOppgaveId = gjenopptaksbehandling.gosysOppgaveId,
            tilbakekreving = gjenopptaksbehandling.tilbakekreving,
            timesPreviouslyExtended = gjenopptaksbehandling.getTimesPreviouslyExtended(),
            requiresGosysOppgave = gjenopptaksbehandling.gosysOppgaveRequired,
        )
    }

    // Does not need its own transaction (and DB connection) during the HTTP calls.
    // The persongalleri lookup uses the repository's own read-only transaction.
    @Transactional(propagation = Propagation.SUPPORTS)
    fun getSakenGjelderView(
        behandling: Behandling,
        person: Person? = null,
    ): BehandlingDetaljerView.SakenGjelderView {
        if (behandling.sakenGjelder.erPerson()) {
            val person = person ?: getSakenGjelderAsPerson(behandling)
            val krrInfo = krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(behandling.sakenGjelder.partId.value)
            return BehandlingDetaljerView.SakenGjelderView(
                id = behandling.sakenGjelder.id,
                identifikator = person.foedselsnr,
                name = person.sammensattNavn,
                sex =
                    person.kjoenn?.let { BehandlingDetaljerView.Sex.valueOf(it) }
                        ?: BehandlingDetaljerView.Sex.UKJENT,
                type = BehandlingDetaljerView.IdType.FNR,
                available = person.doed == null,
                language = krrInfo?.spraak,
                statusList = getStatusList(person, krrInfo),
                address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
                protectedFamilyMembers = getProtectedFamilyMemberViews(behandling),
            )
        } else {
            throw RuntimeException("We don't support where sakenGjelder is virksomhet")
        }
    }

    fun getSakenGjelderViewWithUtsendingskanal(
        behandling: Behandling,
        person: Person? = null,
    ): BehandlingDetaljerView.SakenGjelderViewWithUtsendingskanal {
        val sakenGjelder = behandling.sakenGjelder
        if (sakenGjelder.erPerson()) {
            val person =
                person ?: personService.getPerson(
                    fnr = sakenGjelder.partId.value,
                )
            val krrInfo = krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(sakenGjelder.partId.value)
            val utsendingskanal =
                dokDistKanalService.getUtsendingskanal(
                    mottakerId = sakenGjelder.partId.value,
                    brukerId = sakenGjelder.partId.value,
                    tema = behandling.ytelse.toTema(),
                    saksbehandlerContext = true,
                )
            return BehandlingDetaljerView.SakenGjelderViewWithUtsendingskanal(
                id = sakenGjelder.id,
                identifikator = person.foedselsnr,
                name = person.sammensattNavn,
                sex =
                    person.kjoenn?.let { BehandlingDetaljerView.Sex.valueOf(it) }
                        ?: BehandlingDetaljerView.Sex.UKJENT,
                type = BehandlingDetaljerView.IdType.FNR,
                available = person.doed == null,
                language = krrInfo?.spraak,
                statusList = getStatusList(person, krrInfo),
                address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
                utsendingskanal = utsendingskanal,
                protectedFamilyMembers = getProtectedFamilyMemberViews(behandling),
            )
        } else {
            throw RuntimeException("We don't support where sakenGjelder is virksomhet")
        }
    }

    fun getAvsenderPartView(
        partId: PartId,
        technicalPartId: UUID,
    ): BehandlingDetaljerView.PartView =
        getAvsenderPartView(
            identifier = partId.value,
            isPerson = partId.isPerson(),
            technicalPartId = technicalPartId,
        )

    private fun getAvsenderPartView(
        identifier: String,
        isPerson: Boolean,
        technicalPartId: UUID,
    ): BehandlingDetaljerView.PartView =
        if (isPerson) {
            val person = personService.getPerson(fnr = identifier)
            val krrInfo = krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(identifier)
            BehandlingDetaljerView.PartView(
                id = technicalPartId,
                identifikator = person.foedselsnr,
                name = person.sammensattNavn,
                type = BehandlingDetaljerView.IdType.FNR,
                available = person.doed == null,
                language = krrInfo?.spraak,
                statusList = getStatusList(person, krrInfo),
                address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
            )
        } else {
            val organisasjon = eregClient.hentNoekkelInformasjonOmOrganisasjon(identifier)
            BehandlingDetaljerView.PartView(
                id = technicalPartId,
                identifikator = identifier,
                name = organisasjon.navn.sammensattnavn,
                type = BehandlingDetaljerView.IdType.ORGNR,
                available = organisasjon.isActive(),
                language = null,
                statusList = getStatusList(organisasjon),
                address = getAddress(organisasjon),
            )
        }

    fun getPartView(
        technicalPartId: UUID,
        partId: PartId?,
        navn: String?,
        address: Adresse?,
    ): BehandlingDetaljerView.PartView =
        if (partId != null) {
            getAvsenderPartView(
                identifier = partId.value,
                isPerson = partId.isPerson(),
                technicalPartId = technicalPartId,
            )
        } else {
            BehandlingDetaljerView.PartView(
                id = technicalPartId,
                identifikator = null,
                name = navn ?: "",
                type = null,
                available = true,
                language = null,
                statusList = listOf(),
                address =
                    address?.let {
                        BehandlingDetaljerView.Address(
                            adresselinje1 = it.adresselinje1,
                            adresselinje2 = it.adresselinje2,
                            adresselinje3 = it.adresselinje3,
                            landkode = it.landkode,
                            postnummer = it.postnummer,
                            poststed = it.poststed,
                        )
                    },
            )
        }

    fun getPartViewWithUtsendingskanal(
        technicalPartId: UUID,
        partId: PartId?,
        behandling: Behandling,
        navn: String?,
        address: Adresse?,
    ): BehandlingDetaljerView.PartViewWithUtsendingskanal {
        val utsendingskanal =
            dokDistKanalService.getUtsendingskanal(
                mottakerId = partId?.value,
                brukerId = behandling.sakenGjelder.partId.value,
                tema = behandling.ytelse.toTema(),
                saksbehandlerContext = true,
            )

        val partView =
            getPartView(
                technicalPartId = technicalPartId,
                partId = partId,
                navn = navn,
                address = address,
            )

        return BehandlingDetaljerView.PartViewWithUtsendingskanal(
            id = partView.id,
            identifikator = partView.identifikator,
            name = partView.name,
            type = partView.type,
            available = partView.available,
            language = partView.language,
            statusList = partView.statusList,
            address = partView.address,
            utsendingskanal = utsendingskanal,
        )
    }

    fun getAddress(organisasjon: NoekkelInfoOmOrganisasjon): BehandlingDetaljerView.Address? {
        if (organisasjon.adresse == null) return null

        val poststed =
            if (organisasjon.adresse.landkode == "NO") {
                organisasjon.adresse.postnummer?.let { kodeverkService.getPoststed(it) }
            } else {
                null
            }

        return BehandlingDetaljerView.Address(
            adresselinje1 = organisasjon.adresse.adresselinje1,
            adresselinje2 = organisasjon.adresse.adresselinje2,
            adresselinje3 = organisasjon.adresse.adresselinje3,
            landkode = organisasjon.adresse.landkode,
            postnummer = organisasjon.adresse.postnummer,
            poststed = poststed,
        )
    }

    private fun Person.sikkerhetstiltak(): BehandlingDetaljerView.Sikkerhetstiltak? =
        if (sikkerhetstiltak != null && sikkerhetstiltak.gyldigFraOgMed <= LocalDate.now() &&
            sikkerhetstiltak.gyldigTilOgMed >= LocalDate.now()
        ) {
            BehandlingDetaljerView.Sikkerhetstiltak(
                tiltakstype = BehandlingDetaljerView.Sikkerhetstiltak.Tiltakstype.valueOf(sikkerhetstiltak.tiltakstype.name),
                beskrivelse = sikkerhetstiltak.beskrivelse,
                gyldigFraOgMed = sikkerhetstiltak.gyldigFraOgMed,
                gyldigTilOgMed = sikkerhetstiltak.gyldigTilOgMed,
            )
        } else {
            null
        }

    private fun getProtectedFamilyMemberViews(behandling: Behandling): List<BehandlingDetaljerView.ProtectedFamilyMemberView> {
        val sakenGjelderFnr = behandling.sakenGjelder.partId.value

        // Generelle saker har ikke persongalleri. Ikke slå opp på null (ville gitt IS NULL-treff).
        val fagsakId = behandling.fagsakId
        if (behandling.sakstype == Sakstype.GENERELL_SAK || fagsakId == null) {
            return emptyList()
        }

        val persongalleriEntries =
            sakPersongalleriRepository
                .findByFagsystemAndFagsakId(
                    fagsystem = behandling.fagsystem,
                    fagsakId = fagsakId,
                ).filter { it.foedselsnummer != sakenGjelderFnr }

        return persongalleriEntries.mapNotNull { entry ->
            val protection = personProtectionRepository.findByFoedselsnummer(entry.foedselsnummer)

            if (protection == null) {
                logger.error(
                    "PersonProtection not found for a person in persongalleri for behandling with fagsystem {} and fagsakId {}. See team-logs for details.",
                    behandling.fagsystem,
                    behandling.fagsakId,
                )
                teamLogger.error(
                    "PersonProtection not found for fnr {} in persongalleri for behandling with fagsystem {} and fagsakId {}",
                    entry.foedselsnummer,
                    behandling.fagsystem,
                    behandling.fagsakId,
                )
                return@mapNotNull null
            }

            val statusList = mutableListOf<BehandlingDetaljerView.PartStatus>()

            if (protection.fortrolig) {
                statusList +=
                    BehandlingDetaljerView.PartStatus(
                        status = BehandlingDetaljerView.PartStatus.Status.FORTROLIG,
                    )
            }
            if (protection.strengtFortrolig) {
                statusList +=
                    BehandlingDetaljerView.PartStatus(
                        status = BehandlingDetaljerView.PartStatus.Status.STRENGT_FORTROLIG,
                    )
            }
            if (protection.skjermet) {
                statusList +=
                    BehandlingDetaljerView.PartStatus(
                        status = BehandlingDetaljerView.PartStatus.Status.EGEN_ANSATT,
                    )
            }

            BehandlingDetaljerView.ProtectedFamilyMemberView(
                statusList = statusList,
            )
        }
    }

    fun Behandling.mapToVedtakView(): VedtakView =
        VedtakView(
            id = id,
            utfallId = utfall?.id,
            extraUtfallIdSet = extraUtfallSet.map { it.id }.toSet(),
            hjemmelIdSet = registreringshjemler.map { it.id }.toSet(),
        )

    fun mapToBehandlingFullfoertView(behandling: Behandling): BehandlingFullfoertView =
        BehandlingFullfoertView(
            modified = behandling.modified,
            isAvsluttetAvSaksbehandler = behandling.ferdigstilling != null,
        )

    fun mapToMedunderskriverFlowStateResponse(behandling: Behandling): MedunderskriverFlowStateResponse =
        MedunderskriverFlowStateResponse(
            employee =
                if (behandling.medunderskriver?.saksbehandlerident != null) {
                    SaksbehandlerView(
                        navIdent = behandling.medunderskriver?.saksbehandlerident!!,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(behandling.medunderskriver?.saksbehandlerident!!),
                    )
                } else {
                    null
                },
            modified = behandling.modified,
            flowState = behandling.medunderskriverFlowState,
        )

    fun mapToMedunderskriverWrapped(behandling: Behandling): MedunderskriverWrapped =
        MedunderskriverWrapped(
            employee =
                if (behandling.medunderskriver?.saksbehandlerident != null) {
                    SaksbehandlerView(
                        navIdent = behandling.medunderskriver?.saksbehandlerident!!,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(behandling.medunderskriver?.saksbehandlerident!!),
                    )
                } else {
                    null
                },
            modified = behandling.modified,
            flowState = behandling.medunderskriverFlowState,
        )

    fun mapToMedunderskriverFlowStateView(behandling: Behandling): FlowStateView =
        FlowStateView(
            flowState = behandling.medunderskriverFlowState,
        )

    fun mapToRolView(behandling: Behandling) =
        RolView(
            employee =
                if (behandling.rolIdent != null) {
                    SaksbehandlerView(
                        navIdent = behandling.rolIdent!!,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(behandling.rolIdent!!),
                    )
                } else {
                    null
                },
            flowState = behandling.rolFlowState,
            modified = behandling.modified,
        )

    private fun Feilregistrering?.toView(): BehandlingDetaljerView.FeilregistreringView? =
        this?.let {
            BehandlingDetaljerView.FeilregistreringView(
                feilregistrertAv =
                    SaksbehandlerView(
                        navIdent = it.navIdent,
                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(it.navIdent),
                    ),
                registered = it.registered,
                reason = it.reason,
                fagsystemId = it.fagsystem.id,
            )
        }

    fun getStatusList(
        person: Person,
        krrInfo: DigitalKontaktinformasjon?,
    ): List<BehandlingDetaljerView.PartStatus> {
        val statusList = mutableListOf<BehandlingDetaljerView.PartStatus>()

        if (person.doed != null) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.DEAD,
                    date = person.doed,
                )
        }
        if (person.falskId) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.FALSK_ID,
                )
        }
        if (person.vergemaalEllerFremtidsfullmakt) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.VERGEMAAL,
                )
        }
        if (person.fortrolig) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.FORTROLIG,
                )
        }
        if (person.strengtFortrolig || person.strengtFortroligUtland) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.STRENGT_FORTROLIG,
                )
        }
        if (person.egenAnsatt) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.EGEN_ANSATT,
                )
        }
        if (krrInfo?.reservert == true) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.RESERVERT_I_KRR,
                )
        }
        if (klageLookupGateway.getRepresentasjonsforhold(ident = person.foedselsnr).fullmakt.isNotEmpty()) {
            statusList +=
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.FULLMAKT,
                )
        }

        return statusList
    }

    fun getStatusList(organisasjon: NoekkelInfoOmOrganisasjon): List<BehandlingDetaljerView.PartStatus> {
        val statusList = mutableListOf<BehandlingDetaljerView.PartStatus>()

        if (!organisasjon.isActive()) {
            statusList.add(
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.DELETED,
                    date = organisasjon.opphoersdato,
                ),
            )
        }

        if (organisasjon.isDeltAnsvar()) {
            statusList.add(
                BehandlingDetaljerView.PartStatus(
                    status = BehandlingDetaljerView.PartStatus.Status.DELT_ANSVAR,
                    date = null,
                ),
            )
        }
        return statusList
    }

    fun mapBehandlingToOppgaveView(behandling: Behandling): OppgaveView =
        OppgaveView(
            id = behandling.id.toString(),
            typeId = behandling.type.id,
            ytelseId = behandling.ytelse.id,
            hjemmelIdList = behandling.hjemler.map { it.id },
            registreringshjemmelIdList = behandling.registreringshjemler.map { it.id },
            frist = behandling.frist,
            mottatt = behandling.mottattKlageinstans.toLocalDate(),
            medunderskriver = behandling.toMedunderskriverView(),
            rol = behandling.toROLView(),
            utfallId = behandling.utfall?.id,
            avsluttetAvSaksbehandlerDate = behandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate(),
            isAvsluttetAvSaksbehandler = behandling.ferdigstilling != null,
            tildeltSaksbehandlerident = behandling.tildeling?.saksbehandlerident,
            ageKA = behandling.toAgeInDays(),
            sattPaaVent = behandling.toSattPaaVent(),
            feilregistrert = behandling.feilregistrering?.registered,
            fagsystemId = behandling.fagsystem.id,
            saksnummer = behandling.getSaksnummer(),
            previousSaksbehandler = behandling.toPreviousSaksbehandlerView(),
            datoSendtTilTR = if (behandling is BehandlingITrygderetten) behandling.sendtTilTrygderetten.toLocalDate() else null,
            varsletFrist =
                if (behandling is BehandlingWithVarsletBehandlingstid) {
                    behandling.varsletBehandlingstid?.varsletFrist
                } else {
                    null
                },
            timesPreviouslyExtended = behandling.getTimesPreviouslyExtended(),
            sakenGjelderBeskyttetStatusList = getSakenGjelderStatusList(behandling),
        )

    private fun getSakenGjelderStatusList(behandling: Behandling): List<OppgaveView.PartStatus> {
        if (!behandling.sakenGjelder.erPerson()) {
            return emptyList()
        }
        val person = personService.getPerson(fnr = behandling.sakenGjelder.partId.value)
        val partStatusList = mutableListOf<OppgaveView.PartStatus>()

        if (person.strengtFortrolig || person.strengtFortroligUtland) {
            partStatusList += OppgaveView.PartStatus(status = BehandlingDetaljerView.PartStatus.Status.STRENGT_FORTROLIG)
        } else if (person.fortrolig) {
            partStatusList += OppgaveView.PartStatus(status = BehandlingDetaljerView.PartStatus.Status.FORTROLIG)
        }

        if (person.egenAnsatt) {
            partStatusList += OppgaveView.PartStatus(status = BehandlingDetaljerView.PartStatus.Status.EGEN_ANSATT)
        }

        return partStatusList
    }

    private fun Behandling.toSattPaaVent(): OppgaveView.SattPaaVent? =
        if (sattPaaVent != null) {
            OppgaveView.SattPaaVent(
                from = sattPaaVent!!.from,
                to = sattPaaVent!!.to,
                isExpired = sattPaaVent!!.to.isBefore(LocalDate.now()),
                reason = sattPaaVent!!.reason,
                reasonId = sattPaaVent!!.reasonId,
            )
        } else {
            null
        }
}

fun toEnhetView(enhet: Enhet): EnhetView =
    EnhetView(
        enhetsnr = enhet.enhetsnr,
        navn = enhet.navn,
    )

fun PostadresseResponse.getViewAddress(): BehandlingDetaljerView.Address =
    BehandlingDetaljerView.Address(
        adresselinje1 = adresse?.adresselinje1 ?: "Mangler",
        adresselinje2 = adresse?.adresselinje2,
        adresselinje3 = adresse?.adresselinje3,
        landkode = adresse?.landkode ?: "Mangler",
        postnummer = adresse?.postnummer,
        poststed = adresse?.poststed ?: "Mangler",
    )
