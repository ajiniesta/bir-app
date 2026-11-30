--liquibase formatted sql
--changeset perf:030-headers
-- Contadores desnormalizados en cabeceras para evitar JOIN FETCH de colecciones hijas en listados.

ALTER TABLE mock_exam
    ADD COLUMN question_count INT NOT NULL DEFAULT 0;

UPDATE mock_exam m
SET question_count = sub.cnt
FROM (
    SELECT mock_exam_id, COUNT(*)::INT AS cnt
    FROM mock_exam_question
    GROUP BY mock_exam_id
) sub
WHERE m.id = sub.mock_exam_id;

ALTER TABLE mock_exam_attempt
    ADD COLUMN valid_questions INT NOT NULL DEFAULT 0;

UPDATE mock_exam_attempt a
SET valid_questions = COALESCE(sub.cnt, a.total_questions)
FROM (
    SELECT attempt_id, COUNT(*) FILTER (WHERE correct_letter IS NOT NULL)::INT AS cnt
    FROM mock_exam_attempt_item
    GROUP BY attempt_id
) sub
WHERE a.id = sub.attempt_id;

ALTER TABLE review_session
    ADD COLUMN answered_count INT NOT NULL DEFAULT 0,
    ADD COLUMN correct_count INT NOT NULL DEFAULT 0;

UPDATE review_session rs
SET answered_count = sub.answered,
    correct_count  = sub.correct
FROM (
    SELECT session_id,
           COUNT(*) FILTER (WHERE answered_at IS NOT NULL)::INT AS answered,
           COUNT(*) FILTER (WHERE answered_at IS NOT NULL AND is_correct = TRUE)::INT AS correct
    FROM review_session_item
    GROUP BY session_id
) sub
WHERE rs.id = sub.session_id;

--changeset perf:030-item-snapshots
-- Snapshots ligeros de contexto (user_id, exam_type_id, category) en ítems y estados de aprendizaje
-- para resolver agregaciones GROUP BY e índices covering sin cadenas de 3 JOINs.

ALTER TABLE session_item
    ADD COLUMN user_id BIGINT REFERENCES app_user(id) ON DELETE CASCADE,
    ADD COLUMN exam_type_id BIGINT REFERENCES exam_type(id),
    ADD COLUMN category VARCHAR(100);

UPDATE session_item si
SET user_id      = fs.user_id,
    exam_type_id = q.exam_type_id,
    category     = q.category
FROM free_session fs,
     question q
WHERE si.session_id = fs.id
  AND si.question_id = q.id;

CREATE INDEX idx_session_item_user_answered
    ON session_item(user_id)
    INCLUDE (category, exam_type_id, is_correct)
    WHERE answered_at IS NOT NULL;

CREATE INDEX idx_session_item_answered_global
    ON session_item(exam_type_id)
    INCLUDE (user_id, category, is_correct)
    WHERE answered_at IS NOT NULL;

ALTER TABLE review_session_item
    ADD COLUMN user_id BIGINT REFERENCES app_user(id) ON DELETE CASCADE,
    ADD COLUMN exam_type_id BIGINT REFERENCES exam_type(id),
    ADD COLUMN category VARCHAR(100);

UPDATE review_session_item rsi
SET user_id      = rs.user_id,
    exam_type_id = q.exam_type_id,
    category     = q.category
FROM review_session rs,
     question q
WHERE rsi.session_id = rs.id
  AND rsi.question_id = q.id;

CREATE INDEX idx_review_session_item_user_answered
    ON review_session_item(user_id)
    INCLUDE (category, exam_type_id, is_correct)
    WHERE answered_at IS NOT NULL;

CREATE INDEX idx_review_session_item_answered_global
    ON review_session_item(exam_type_id)
    INCLUDE (user_id, category, is_correct)
    WHERE answered_at IS NOT NULL;

ALTER TABLE mock_exam_attempt_item
    ADD COLUMN user_id BIGINT REFERENCES app_user(id) ON DELETE CASCADE;

UPDATE mock_exam_attempt_item mai
SET user_id = ma.user_id
FROM mock_exam_attempt ma
WHERE mai.attempt_id = ma.id;

CREATE INDEX idx_mock_exam_attempt_item_user_valid
    ON mock_exam_attempt_item(user_id, attempt_id)
    INCLUDE (category, is_correct)
    WHERE answered_at IS NOT NULL AND correct_letter IS NOT NULL;

ALTER TABLE user_question_status
    ADD COLUMN exam_type_id BIGINT REFERENCES exam_type(id);

UPDATE user_question_status uqs
SET exam_type_id = q.exam_type_id
FROM question q
WHERE uqs.question_id = q.id;

DROP INDEX IF EXISTS idx_user_question_status_user_status;

CREATE INDEX idx_user_question_status_user_status_exam_updated
    ON user_question_status(user_id, status, exam_type_id, updated_at DESC);
