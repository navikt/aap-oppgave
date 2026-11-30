-- Arena-maksdato og kravdato per behandling, lagret slik det er mottatt fra behandlingsflyt.
-- Finnes bare for førstegangsbehandlinger der personen har en Arena-sak med maksdato.
CREATE TABLE NY_SAK_ETTER_OPPHOR_ARENA
(
    BEHANDLING_REF      UUID PRIMARY KEY,
    ER_KANT_I_KANT      BOOLEAN      NOT NULL,
    MAKSDATO            DATE         NOT NULL,
    KRAVDATO            DATE         NOT NULL,
    OPPRETTET_TIDSPUNKT TIMESTAMP(3) NOT NULL DEFAULT current_timestamp,
    ENDRET_TIDSPUNKT    TIMESTAMP(3) NOT NULL DEFAULT current_timestamp
);

ALTER TABLE FILTER
    ADD COLUMN KUN_KANT_I_KANT BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN KRAVDATO_FOM    DATE,
    ADD COLUMN KRAVDATO_TOM    DATE;
