--liquibase formatted sql
--changeset perf:028
-- Índices faltantes en claves foráneas, filtros frecuentes y ordenaciones por fecha.

CREATE INDEX IF NOT EXISTS idx_mock_exam_attempt_item_question
    ON mock_exam_attempt_item(question_id)
    WHERE question_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_answer_proposal_proposed_by
    ON answer_proposal(proposed_by);

CREATE INDEX IF NOT EXISTS idx_answer_proposal_status_created
    ON answer_proposal(status, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_answer_proposal_created
    ON answer_proposal(created_at ASC);

CREATE INDEX IF NOT EXISTS idx_review_session_user_active
    ON review_session(user_id, created_at DESC, id DESC)
    WHERE finished_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_mock_exam_attempt_user_exam
    ON mock_exam_attempt(user_id, mock_exam_id, started_at DESC);

CREATE INDEX IF NOT EXISTS idx_mock_exam_attempt_user_finished
    ON mock_exam_attempt(user_id)
    WHERE finished_at IS NOT NULL;
