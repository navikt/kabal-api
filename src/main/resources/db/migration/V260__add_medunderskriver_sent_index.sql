-- Supports GET /search/oppgaver/uferdige and /search/oppgaver/paavent: open behandlinger sent to a given medunderskriver.
-- Flow state 2 is FlowState.SENT.
CREATE INDEX IF NOT EXISTS behandling_medunderskriver_sent_idx
    ON klage.behandling (medunderskriverident)
    WHERE medunderskriver_flow_state_id = '2'
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;
