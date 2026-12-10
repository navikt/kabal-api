UPDATE klage.behandling
SET feilregistrering_nav_ident    = 'J158513',
    feilregistrering_registered   = NOW(),
    feilregistrering_reason       = 'Teknisk feilregistrering grunnet sammenslåing av to saker i TR.',
    feilregistrering_fagsystem_id = '23',
    modified                      = NOW()
WHERE id = '2354fc37-d4b8-4537-8330-995dbdb0b4c5';
