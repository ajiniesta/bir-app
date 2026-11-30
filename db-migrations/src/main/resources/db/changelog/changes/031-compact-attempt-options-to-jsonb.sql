--liquibase formatted sql
--changeset perf:031-options-jsonb
-- Compacta las opciones congeladas de cada ítem de intento de simulacro en una columna JSONB,
-- eliminando el 80% de filas por intento y el JOIN con mock_exam_attempt_item_option.

ALTER TABLE mock_exam_attempt_item
    ADD COLUMN options_json JSONB NOT NULL DEFAULT '[]'::jsonb;

UPDATE mock_exam_attempt_item mai
SET options_json = sub.opts
FROM (
    SELECT item_id,
           jsonb_agg(
               jsonb_build_object(
                   'letter', btrim(letter),
                   'text', text,
                   'isCorrect', is_correct
               )
               ORDER BY letter ASC
           ) AS opts
    FROM mock_exam_attempt_item_option
    GROUP BY item_id
) sub
WHERE mai.id = sub.item_id;

DROP TABLE mock_exam_attempt_item_option;
