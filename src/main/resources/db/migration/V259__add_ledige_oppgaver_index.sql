-- Supports GET /search/oppgaver/ledige: unassigned, open behandlinger filtered by ytelse.
CREATE INDEX IF NOT EXISTS behandling_ledige_ytelse_idx
    ON klage.behandling (ytelse_id)
    WHERE tildelt_saksbehandlerident IS NULL
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;
