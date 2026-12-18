-- Køer for § 11-12-vurderinger av Arena-saker fra aap-arena-unntaksvurdering-backend.
-- Vurdering gjøres av veileder på Nav-kontor (9101), beslutning av NAY (9102).
insert into filter (navn, beskrivelse, opprettet_av, opprettet_tidspunkt)
values ('Unntaksvurdering 11-12 kontor', 'Vurdere § 11-12 for Arena-saker - Nav-kontor', 'Kelvin', current_timestamp);
insert into filter (navn, beskrivelse, opprettet_av, opprettet_tidspunkt)
values ('Beslutter - unntaksvurdering 11-12', 'Beslutte § 11-12 for Arena-saker', 'Kelvin', current_timestamp);

insert into filter_behandlingstype (filter_id, behandlingstype)
values ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), 'ARENA_UNNTAK_11_12'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), 'ARENA_UNNTAK_11_12');

insert into filter_avklaringsbehovtype (filter_id, avklaringsbehovtype)
values ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), '9101'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), '9102');

insert into filter_enhet (filter_id, enhet, filter_modus)
values ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), 'ALLE', 'INKLUDER'),
       ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), '4491', 'EKSKLUDER'),
       ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), '4483', 'EKSKLUDER'),
       ((select id from filter where navn = 'Unntaksvurdering 11-12 kontor'), '4402', 'EKSKLUDER'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), '2103', 'INKLUDER'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), '4491', 'INKLUDER'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), '4483', 'INKLUDER'),
       ((select id from filter where navn = 'Beslutter - unntaksvurdering 11-12'), '4402', 'INKLUDER');
