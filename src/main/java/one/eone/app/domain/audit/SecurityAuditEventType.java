package one.eone.app.domain.audit;

public enum SecurityAuditEventType {
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    ACCOUNT_LOCKED,
    REFRESH_TOKEN_REUSE_DETECTED,
    ROLE_PERMISSIONS_UPDATED,
    PASSWORD_CHANGED
}
