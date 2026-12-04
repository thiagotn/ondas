-- Terceiro nível de visibilidade: `publica`.
--
-- A escada fica privada → todos → publica. `todos` continua sendo "qualquer
-- CONTA"; `publica` é "qualquer pessoa, inclusive quem não tem login". É valor
-- novo em vez de um `todos` ampliado porque o que já está marcado `todos` foi
-- marcado quando a palavra queria dizer contas — ampliar abriria ao mundo, no
-- dia do deploy, faixas que ninguém decidiu abrir.
--
-- Nenhuma linha muda: é só a peneira que aceita um valor a mais. Quem grava
-- `publica` é o painel de admin (`PATCH /api/admin/faixas/{id}`), nunca o dono
-- pela rota de sessão — ver `VisibilidadeValida` em internal/acervo/shares.go.
ALTER TABLE tracks DROP CONSTRAINT IF EXISTS tracks_visibilidade_ck;
ALTER TABLE tracks ADD CONSTRAINT tracks_visibilidade_ck
    CHECK (visibilidade IN ('privada', 'todos', 'publica'));

-- O CHECK de `ingest_jobs.visibilidade` fica como está, de propósito: faixa não
-- NASCE pública. Publicar é um ato sobre faixa que já existe.

-- A listagem do visitante é `WHERE visibilidade = 'publica'`, sem dono para
-- filtrar antes. Parcial porque as públicas são um punhado entre milhares.
CREATE INDEX IF NOT EXISTS tracks_publicas_idx
    ON tracks (created_at DESC) WHERE visibilidade = 'publica';
