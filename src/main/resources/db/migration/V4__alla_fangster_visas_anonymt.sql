-- Alla fångster visas nu alltid för andra på kartan, och alltid anonymt (utan ägarens namn eller e-post).
-- Därför behövs inget val per fångst längre. Kartfrågan använder det vanliga indexet fangst_punkt_gist_idx från V1.
DROP INDEX IF EXISTS fangst_delad_punkt_gist_idx;
ALTER TABLE fangst DROP COLUMN delad;
