-- Fångster kan visas anonymt för andra användare på kartan (utan ägarens namn eller e-post).
-- Befintliga fångster delas inte: de sparades innan valet fanns, så ägaren har inte sagt ja.
ALTER TABLE fangst ADD COLUMN delad BOOLEAN NOT NULL DEFAULT FALSE;

-- Kartan frågar efter delade fångster inom det område som syns. Indexet täcker bara delade rader.
CREATE INDEX fangst_delad_punkt_gist_idx ON fangst USING GIST (punkt) WHERE delad;
