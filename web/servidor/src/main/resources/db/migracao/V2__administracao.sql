-- Administração de usuários (01/12/2026).
-- email: para os avisos do Helplixo (conta criada, senha redefinida...). Opcional.
-- administrador: pode entrar no Helplixo Admin (criar, editar, desativar usuários e redefinir senhas). Independe do cargo.
-- trocar_senha: a senha atual é temporária (dada pelo administrador); no próximo acesso a pessoa precisa escolher a dela.
alter table usuario add column email text;
alter table usuario add column administrador boolean not null default false;
alter table usuario add column trocar_senha boolean not null default false;
alter table usuario add constraint usuario_login_valido check (login ~ '^[a-z][a-z0-9._-]{2,29}$');
