CREATE INDEX behandling_trygderetten_saksnummer_idx ON klage.behandling (trygderetten_saksnummer) WHERE trygderetten_saksnummer IS NOT NULL;
