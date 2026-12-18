-- medunderskriver_enhet on klage.behandling has existed since V3, but was never set. It is now set when the medunderskriver is set.
ALTER TABLE klage.behandling_aud
    ADD COLUMN medunderskriver_enhet TEXT;

-- Supports the enhet lists under /search: open behandlinger sent to a medunderskriver in a given enhet.
-- Flow state 2 is FlowState.SENT.
CREATE INDEX IF NOT EXISTS behandling_medunderskriver_enhet_sent_idx
    ON klage.behandling (medunderskriver_enhet)
    WHERE medunderskriver_flow_state_id = '2'
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;
