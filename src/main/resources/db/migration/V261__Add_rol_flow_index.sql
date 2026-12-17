-- Supports the ROL and KROL lists under /search. Flow state 2 is FlowState.SENT and 3 is FlowState.RETURNED.

-- Ledige and uferdige: open behandlinger sent to ROL, with or without an assigned ROL.
CREATE INDEX IF NOT EXISTS behandling_rol_sent_idx
    ON klage.behandling (rol_ident)
    WHERE rol_flow_state_id = '2'
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;

-- Returnerte: like kabal-search, these lists include avsluttede behandlinger, so they are not excluded here.
CREATE INDEX IF NOT EXISTS behandling_rol_returned_idx
    ON klage.behandling (rol_ident, rol_returned_date)
    WHERE rol_flow_state_id = '3'
        AND feilregistrering_registered IS NULL;
