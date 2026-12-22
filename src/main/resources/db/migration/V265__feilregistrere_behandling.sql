UPDATE klage.behandling
SET feilregistrering_nav_ident    = 'J158513',
    feilregistrering_registered   = NOW(),
    feilregistrering_reason       = 'Teknisk feilregistrering grunnet feil valg av sbh.',
    feilregistrering_fagsystem_id = '23',
    modified                      = NOW()
WHERE id = '58224103-fe04-4e9f-b7aa-d38a04886e6e';
