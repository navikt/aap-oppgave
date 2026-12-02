-- Arena-maksdato og krav fra og med-dato per behandling, lagret slik det er mottatt fra behandlingsflyt.
-- Finnes bare for førstegangsbehandlinger der personen har en Arena-sak med maksdato.
CREATE TABLE NY_SAK_ETTER_OPPHOR_ARENA
(
    BEHANDLING_REF      UUID PRIMARY KEY,
    ER_KANT_I_KANT      BOOLEAN      NOT NULL,
    MAKSDATO            DATE         NOT NULL,
    KRAV_FRADATO        DATE,
    OPPRETTET_TIDSPUNKT TIMESTAMP(3) NOT NULL DEFAULT current_timestamp,
    ENDRET_TIDSPUNKT    TIMESTAMP(3) NOT NULL DEFAULT current_timestamp
);

ALTER TABLE FILTER
    ADD COLUMN KUN_NY_SAK_ETTER_OPPHOR BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO FILTER (NAVN, BESKRIVELSE, OPPRETTET_AV, OPPRETTET_TIDSPUNKT, KUN_NY_SAK_ETTER_OPPHOR)
VALUES ('Ny sak etter opphør', 'Førstegangsbehandlinger som er ny sak etter opphør i Arena', 'Kelvin',
        current_timestamp, TRUE);

INSERT INTO FILTER_ENHET (FILTER_ID, ENHET, FILTER_MODUS)
VALUES ((SELECT ID FROM FILTER WHERE NAVN = 'Ny sak etter opphør'), 'ALLE', 'INKLUDER');
