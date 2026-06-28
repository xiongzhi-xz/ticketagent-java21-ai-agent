-- V2: 插入三个演示用户（密码均为 BCrypt 加密）
-- user/user123 (USER), agent/agent123 (AGENT), admin/admin123 (ADMIN)

INSERT INTO sys_user (username, password, role, nickname, status) VALUES
('user', '$2a$10$n/3ycs1iOH/FROxONp3zYeFI/EeTBrxCh2pIol2WPRsXYpM1Oa1uq', 'USER', '演示用户', 'ACTIVE'),
('agent', '$2a$10$vFS19Cc9eTerP8H6roonPuCJ1E7OIaDA9vqzsAU8V6Ibr.FOdlEv2', 'AGENT', '演示坐席', 'ACTIVE'),
('admin', '$2a$10$wRJC65Hxr94eCP5MfQ1dC.pVy9.R8lo5rXC5dYP/W2FJv6Ydy/J4K', 'ADMIN', '管理员', 'ACTIVE');
