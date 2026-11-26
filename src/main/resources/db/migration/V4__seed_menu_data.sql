-- Optional Detachable Module: MENU_MANAGE Permission & Default Menu Tree Seed

INSERT INTO permissions (code, description)
VALUES ('MENU_MANAGE', '시스템 메뉴 등록·수정·삭제 관리')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'ROLE_ADMIN'
  AND p.code = 'MENU_MANAGE'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- Root Menus
INSERT INTO menus (parent_id, code, name, path, icon, sort_order, required_permission, visible)
VALUES (NULL, 'DASHBOARD', '대시보드', '/dashboard', 'layout-dashboard', 1, NULL, TRUE),
       (NULL, 'MY_PROFILE', '내 계정 설정', '/settings/profile', 'user-cog', 2, 'USER_READ', TRUE),
       (NULL, 'SYSTEM_ADMIN', '시스템 관리', NULL, 'shield-check', 10, NULL, TRUE)
ON CONFLICT (code) DO NOTHING;

-- Child Menus under SYSTEM_ADMIN
INSERT INTO menus (parent_id, code, name, path, icon, sort_order, required_permission, visible)
SELECT parent.id, child.code, child.name, child.path, child.icon, child.sort_order, child.required_permission, TRUE
FROM menus parent
CROSS JOIN (
    VALUES ('ADMIN_ROLES', '역할·권한 관리', '/admin/roles', 'key-round', 1, 'ROLE_READ'),
           ('ADMIN_MENUS', '메뉴 관리', '/admin/menus', 'list-tree', 2, 'MENU_MANAGE'),
           ('ADMIN_AUDITS', '보안 감사 로그', '/admin/audit-logs', 'file-search', 3, 'AUDIT_READ')
) AS child(code, name, path, icon, sort_order, required_permission)
WHERE parent.code = 'SYSTEM_ADMIN'
ON CONFLICT (code) DO NOTHING;
