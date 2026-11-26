-- Core RBAC Seed Data (Roles, Permissions, Role-Permission Mappings)
-- Note: MENU_MANAGE and menu rows are intentionally isolated in V4__seed_menu_data.sql

INSERT INTO roles (code, name, description)
VALUES ('ROLE_ADMIN', '시스템 관리자', '전체 시스템 및 권한 관리 역할'),
       ('ROLE_USER', '일반 사용자', '기본 가입 회원 역할')
ON CONFLICT (code) DO NOTHING;

INSERT INTO permissions (code, description)
VALUES ('USER_READ', '내 프로필 및 기본 회원 정보 조회'),
       ('USER_WRITE', '내 프로필 및 비밀번호 수정'),
       ('ROLE_READ', '역할 및 권한 매핑 목록 조회'),
       ('ROLE_MANAGE', '역할별 권한 매핑 변경'),
       ('AUDIT_READ', '보안 감사 로그 조회')
ON CONFLICT (code) DO NOTHING;

-- Grant all core permissions to ROLE_ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'ROLE_ADMIN'
  AND p.code IN ('USER_READ', 'USER_WRITE', 'ROLE_READ', 'ROLE_MANAGE', 'AUDIT_READ')
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- Grant baseline self-service permissions to ROLE_USER
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'ROLE_USER'
  AND p.code IN ('USER_READ', 'USER_WRITE')
ON CONFLICT (role_id, permission_id) DO NOTHING;
