--liquibase formatted sql
--changeset perf:029-ext
CREATE EXTENSION IF NOT EXISTS pg_trgm;

--changeset perf:029-functions splitStatements:false
CREATE OR REPLACE FUNCTION bir_normalize_text(val TEXT)
RETURNS TEXT
LANGUAGE sql
IMMUTABLE PARALLEL SAFE
AS $$
    SELECT btrim(
        regexp_replace(
            lower(
                translate(
                    coalesce(val, ''),
                    'áéíóúüñÁÉÍÓÚÜÑàèìòùÀÈÌÒÙâêîôûÂÊÎÔÛäëïöÄËÏÖçÇ',
                    'aeiouunAEIOUUNaeiouAEIOUaeiouAEIOUaeioAEIOcC'
                )
            ),
            '\s+',
            ' ',
            'g'
        )
    );
$$;

CREATE OR REPLACE FUNCTION bir_parse_tags_norm(raw_tag TEXT)
RETURNS TEXT[]
LANGUAGE sql
IMMUTABLE PARALLEL SAFE
AS $$
    SELECT CASE
        WHEN raw_tag IS NULL OR btrim(raw_tag) = '' THEN '{}'::TEXT[]
        ELSE coalesce(
            ARRAY(
                SELECT DISTINCT lower(btrim(tok))
                FROM unnest(string_to_array(raw_tag, ',')) AS tok
                WHERE btrim(tok) <> ''
                ORDER BY lower(btrim(tok))
            ),
            '{}'::TEXT[]
        )
    END;
$$;

CREATE OR REPLACE FUNCTION bir_question_has_tag(tags_norm TEXT[], tag_needle TEXT)
RETURNS BOOLEAN
LANGUAGE sql
IMMUTABLE PARALLEL SAFE
AS $$
    SELECT tags_norm @> ARRAY[lower(btrim(tag_needle))];
$$;

CREATE OR REPLACE FUNCTION bir_question_overlaps_tags(tags_norm TEXT[], tags_delimited TEXT)
RETURNS BOOLEAN
LANGUAGE sql
IMMUTABLE PARALLEL SAFE
AS $$
    SELECT tags_norm && string_to_array(tags_delimited, E'\n');
$$;

--changeset perf:029-columns
-- Columnas generadas y banderas desnormalizadas en question para búsquedas GIN y filtrado sin JOIN a answer_option.
DROP INDEX IF EXISTS idx_question_tag;

ALTER TABLE question
    ADD COLUMN text_norm TEXT GENERATED ALWAYS AS (bir_normalize_text(text)) STORED,
    ADD COLUMN tags_norm TEXT[] GENERATED ALWAYS AS (bir_parse_tags_norm(tag)) STORED,
    ADD COLUMN has_correct_option BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN correct_letter CHAR(1);

UPDATE question q
SET correct_letter = sub.letter,
    has_correct_option = TRUE
FROM (
    SELECT DISTINCT ON (ao.question_id)
           ao.question_id,
           ao.letter
    FROM answer_option ao
    WHERE ao.is_correct = TRUE
    ORDER BY ao.question_id, ao.letter ASC
) sub
WHERE q.id = sub.question_id;

CREATE INDEX idx_question_text_norm_trgm
    ON question USING GIN (text_norm gin_trgm_ops);

CREATE INDEX idx_question_exam_text_md5
    ON question(exam_type_id, md5(text_norm));

CREATE INDEX idx_question_tags_norm_gin
    ON question USING GIN (tags_norm);

CREATE INDEX idx_question_exam_category_id
    ON question(exam_type_id, category, id DESC);

CREATE INDEX idx_question_playable_pool
    ON question(exam_type_id, category, id DESC)
    WHERE has_correct_option = TRUE;
