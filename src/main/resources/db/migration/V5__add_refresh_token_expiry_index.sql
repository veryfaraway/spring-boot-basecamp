-- V5: Refresh Token 만료 정리 작업(RefreshTokenCleanupJob)용 인덱스
-- DELETE FROM refresh_tokens WHERE expires_at < ? 가 전체 테이블 스캔이 되지 않도록 한다.
-- NOTE: 이미 커밋된 V1을 수정하지 않고 새 버전으로 추가한다 (Flyway 체크섬 불일치 방지).

CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);
