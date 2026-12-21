
INSERT INTO permission(name) VALUES
    ('users.manage'), ('roles.manage'), ('settings.manage'), ('statistics.view'), ('audit.view'),
    ('articles.view'), ('articles.create'), ('articles.update'), ('articles.delete'),
    ('categories.manage'), ('suppliers.manage'), ('departments.manage'),
    ('stock.manage'), ('stock.inventory'), ('requests.create'), ('requests.view.own'),
    ('requests.view.department'), ('requests.approve.chef'), ('requests.validate.stock'),
    ('reports.generate'), ('exports.generate'), ('orders.manage');

INSERT INTO app_role(name, core) VALUES
    ('super-admin', true), ('responsable-stock', true), ('chef-service', true), ('employe', true);

INSERT INTO role_permission (role_id, permission_name)
SELECT role.id, permission.name
FROM app_role role CROSS JOIN permission
WHERE role.name = 'super-admin'
   OR (role.name = 'responsable-stock' AND permission.name IN (
       'articles.view', 'articles.create', 'articles.update', 'articles.delete', 'categories.manage',
       'suppliers.manage', 'stock.manage', 'stock.inventory', 'requests.view.department',
       'requests.validate.stock', 'reports.generate', 'exports.generate', 'statistics.view', 'orders.manage'))
   OR (role.name = 'chef-service' AND permission.name IN (
       'articles.view', 'requests.create', 'requests.view.own', 'requests.view.department', 'requests.approve.chef'))
   OR (role.name = 'employe' AND permission.name IN (
       'articles.view', 'requests.create', 'requests.view.own'));

INSERT INTO app_setting(setting_key, value, type, setting_group)
VALUES ('app_name', 'UEMF Stock', 'string', 'general');
