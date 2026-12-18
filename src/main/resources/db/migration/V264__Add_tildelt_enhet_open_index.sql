-- Supports the enhet lists under /search (enhetens uferdige and the saksbehandler and medunderskriver dropdowns):
-- open, tildelte behandlinger in a given enhet. behandling_tildelt_enhet also covers avsluttede behandlinger,
-- which are most of the rows per enhet.
CREATE INDEX IF NOT EXISTS behandling_tildelt_enhet_open_idx
    ON klage.behandling (tildelt_enhet)
    WHERE tildelt_saksbehandlerident IS NOT NULL
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;
