-- Supports every «på vent» list under /search: mine, enhetens, Trygderetten and anketeamet.
-- Only behandlinger currently on vent, sorted by satt_paa_vent_to, the default sort for these lists.
CREATE INDEX IF NOT EXISTS behandling_paa_vent_idx
    ON klage.behandling (satt_paa_vent_to)
    WHERE satt_paa_vent_from IS NOT NULL
        AND dato_behandling_avsluttet_av_saksbehandler IS NULL
        AND feilregistrering_registered IS NULL;
