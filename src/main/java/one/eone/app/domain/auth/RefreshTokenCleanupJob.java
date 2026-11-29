package one.eone.app.domain.auth;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 만료된 Refresh Token 행을 주기적으로 삭제한다.
 *
 * <p>RTR(Refresh Token Rotation)은 로그인·갱신마다 행을 하나씩 추가하므로 정리 작업이 없으면 테이블이 끝없이 커진다.
 * 이미 사용(used)된 토큰도 재사용 탐지를 위해 <strong>만료 전까지는</strong> 남겨 두어야 하므로, 삭제 기준은 오직
 * {@code expires_at}이다.
 *
 * <p>DELETE는 멱등이므로 다중 인스턴스에서 동시에 실행되어도 결과가 같다. 분산 락(ShedLock)은 정리량이
 * 매우 커져 중복 실행 비용이 문제가 될 때 도입한다.
 */
@Component
public class RefreshTokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;

    @Autowired
    public RefreshTokenCleanupJob(RefreshTokenRepository refreshTokenRepository) {
        this(refreshTokenRepository, Clock.systemUTC());
    }

    RefreshTokenCleanupJob(RefreshTokenRepository refreshTokenRepository, Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.security.jwt.cleanup-cron:0 30 3 * * *}", zone = "UTC")
    @Transactional
    public int purgeExpiredTokens() {
        Instant now = clock.instant();
        int deleted = refreshTokenRepository.deleteAllExpiredBefore(now);
        if (deleted > 0) {
            log.info("Purged expired refresh tokens: count={}, threshold={}", deleted, now);
        }
        return deleted;
    }
}
